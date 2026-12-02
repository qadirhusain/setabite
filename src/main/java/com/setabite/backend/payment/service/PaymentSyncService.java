package com.setabite.backend.payment.service;

import com.setabite.backend.hiring.entity.HireRequest;
import com.setabite.backend.hiring.entity.PlanOrder;
import com.setabite.backend.hiring.enums.ExtraFeeStatus;
import com.setabite.backend.hiring.enums.HireStatus;
import com.setabite.backend.hiring.enums.OrderStatus;
import com.setabite.backend.hiring.repository.HireRequestRepository;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.payment.util.Money;
import com.setabite.backend.payment.razorpay.RazorpayClient;
import com.setabite.backend.payment.razorpay.RazorpayClient.RzpPayment;
import com.setabite.backend.payment.entity.Payment;
import com.setabite.backend.payment.enums.*;
import com.setabite.backend.payment.event.PaymentEvents;
import com.setabite.backend.payment.repository.PaymentRefundRepository;
import com.setabite.backend.payment.repository.PaymentRepository;
import com.setabite.backend.user.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Optional;

/**
 * Payment ka SINGLE source of truth logic. Webhook, browser verify, reconciliation job, admin resync:
 * sab yahin aate hain. Har call idempotent hai, aur ek order/hire ke saare payments us row ke lock se serialize hote hain.
 * <p>
 * Lock order (deadlock se bachne ke liye har jagah same): order|hire row  ->  payment row.
 */
@Service
public class PaymentSyncService {

    private static final Logger log = LoggerFactory.getLogger(PaymentSyncService.class);

    public enum Result { DONE, UNKNOWN_ORDER, IGNORED }

    private final PlanOrderRepository orderRepo;
    private final HireRequestRepository hireRepo;
    private final PaymentRepository payRepo;
    private final PaymentRefundRepository refundRepo;
    private final PaymentActionRunner.RefundService refundService;
    private final RazorpayClient client;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public PaymentSyncService(PlanOrderRepository orderRepo, HireRequestRepository hireRepo,
                              PaymentRepository payRepo, PaymentRefundRepository refundRepo,
                              PaymentActionRunner.RefundService refundService, RazorpayClient client,
                              ApplicationEventPublisher events, PlatformTransactionManager ptm) {
        this.orderRepo = orderRepo;
        this.hireRepo = hireRepo;
        this.payRepo = payRepo;
        this.refundRepo = refundRepo;
        this.refundService = refundService;
        this.client = client;
        this.events = events;
        this.tx = new TransactionTemplate(ptm);
    }

    // ------------------------------------------------------------------ entry points

    /** Razorpay se payment fetch karke sync (HTTP transaction ke bahar hota hai) */
    public Result syncFromRazorpay(String razorpayPaymentId) {
        return sync(client.fetchPayment(razorpayPaymentId));
    }

    /** Razorpay order ke saare payments fetch karke sync. RazorpayException caller handle kare. */
    public void reconcileRazorpayOrder(String razorpayOrderId) {
        for (RzpPayment p : client.fetchOrderPayments(razorpayOrderId)) {
            sync(p);
        }
    }

    /** Outer transaction ho to usi mein judta hai (webhook processor), warna apni transaction banata hai */
    public Result sync(RzpPayment p) {
        Result r = tx.execute(s -> doSync(p));
        return r == null ? Result.IGNORED : r;
    }

    // ------------------------------------------------------------------ core

    private Result doSync(RzpPayment p) {
        if (p.id() == null || p.orderId() == null) return Result.IGNORED; // order ke bina payment capture hi nahi hota
        PaymentStatus incoming = PaymentStatus.fromRazorpay(p.status(), p.amount(), p.amountRefunded());
        if (incoming == null) return Result.IGNORED; // 'created' jaise intermediate status

        PlanOrder order;
        HireRequest hire = null;
        Optional<PlanOrder> po = orderRepo.findByRazorpayOrderId(p.orderId());
        if (po.isPresent()) {
            order = orderRepo.findByIdForUpdate(po.get().getId()).orElseThrow();
        } else {
            Optional<HireRequest> ho = hireRepo.findByRazorpayOrderId(p.orderId());
            if (ho.isEmpty()) return Result.UNKNOWN_ORDER;
            hire = hireRepo.findByIdForUpdate(ho.get().getId()).orElseThrow();
            order = hire.getOrder();
        }
        boolean forHire = hire != null;

        Payment pay = payRepo.findByRazorpayPaymentId(p.id()).orElse(null);
        boolean isNew = pay == null;
        if (isNew) {
            pay = new Payment();
            pay.setPurpose(forHire ? PaymentPurpose.EXTRA_FEE : PaymentPurpose.PLAN);
            pay.setOrderId(order.getId());
            pay.setHireId(forHire ? hire.getId() : null);
            pay.setRazorpayPaymentId(p.id());
            pay.setRazorpayOrderId(p.orderId());
            pay.setStatus(incoming);
        } else if (incoming.rank() > pay.getStatus().rank()) {
            pay.setStatus(incoming); // status kabhi peeche nahi jaata (out-of-order webhook safe)
        }
        pay.setAmountPaise(p.amount());
        pay.setCurrency(p.currency() == null ? Money.CURRENCY : p.currency());
        if (p.method() != null) pay.setMethod(p.method());
        pay.setAmountRefundedPaise(Math.max(pay.getAmountRefundedPaise(), p.amountRefunded()));
        if (incoming == PaymentStatus.FAILED) {
            pay.setErrorCode(trunc(p.errorCode(), 100));
            pay.setErrorDescription(trunc(p.errorDescription(), 500));
        }
        pay = payRepo.saveAndFlush(pay);

        PaymentStatus st = pay.getStatus();
        if (st == PaymentStatus.FAILED) return Result.DONE;

        long expected = forHire ? hire.getExtraFeePaise() : order.getAmountPaise();
        boolean amountOk = pay.getAmountPaise() == expected && Money.CURRENCY.equals(pay.getCurrency());

        // ---------- AUTHORIZED: capture karna hai ya nahi
        if (st == PaymentStatus.AUTHORIZED) {
            if (!pay.isCapturePending() && pay.getActionAttempts() == 0 && pay.getDisposition() == Disposition.PENDING) {
                Disposition d = evaluate(order, hire, amountOk);
                if (d == Disposition.APPLIED) {
                    pay.setCapturePending(true);
                    pay.setNextActionAt(Instant.now());
                    events.publishEvent(new PaymentEvents.ActionsQueued());
                } else if (d == Disposition.AMOUNT_MISMATCH && isNew) {
                    alert("Razorpay amount mismatch (authorized)",
                            "Payment " + pay.getRazorpayPaymentId() + " ka amount " + pay.getAmountPaise()
                                    + " paise hai, expected " + expected + ". Capture nahi kiya, Razorpay auto-refund karega.");
                } else {
                    log.info("Authorized payment {} capture nahi kar rahe ({}); Razorpay auto-refund karega",
                            pay.getRazorpayPaymentId(), d);
                }
            }
            payRepo.save(pay);
            return Result.DONE;
        }

        // ---------- CAPTURED / REFUNDED
        if (pay.getCapturedAt() == null) pay.setCapturedAt(Instant.now());
        pay.setCapturePending(false);

        if (pay.getDisposition() == Disposition.PENDING) {
            Disposition d = evaluate(order, hire, amountOk);
            pay.setDisposition(d);
            switch (d) {
                case APPLIED -> apply(order, hire, pay);
                case DUPLICATE -> queueAutoRefund(pay, RefundReason.AUTO_DUPLICATE,
                        "Order/extra fee pehle se paid tha, duplicate payment");
                case LATE -> queueAutoRefund(pay, RefundReason.AUTO_LATE,
                        "Order expire/cancel ho chuka tha, late payment");
                case AMOUNT_MISMATCH -> alert("Razorpay amount mismatch (captured)",
                        "Payment " + pay.getRazorpayPaymentId() + " capture ho gaya lekin amount " + pay.getAmountPaise()
                                + " paise hai, expected " + expected + ". Order activate NAHI kiya. Admin panel se refund/decision lein.");
                default -> { }
            }
        }

        // Razorpay dashboard se ya admin se poora refund ho gaya
        if (pay.getDisposition() == Disposition.APPLIED && st == PaymentStatus.REFUNDED) {
            onFullRefund(order, hire);
        }
        payRepo.save(pay);
        return Result.DONE;
    }

    // ------------------------------------------------------------------ decisions

    /** Ek captured (ya capture hone wale) payment ke saath kya karna hai */
    private Disposition evaluate(PlanOrder order, HireRequest hire, boolean amountOk) {
        if (!amountOk) return Disposition.AMOUNT_MISMATCH;
        if (hire == null) {
            return switch (order.getStatus()) {
                case PENDING_PAYMENT -> order.getPaidPaymentId() == null ? Disposition.APPLIED : Disposition.DUPLICATE;
                case ACTIVE -> Disposition.DUPLICATE; // pehle payment ya admin manual confirm se paid
                case CANCELLED, EXPIRED, REFUNDED -> Disposition.LATE;
            };
        }
        if (hire.getStatus() != HireStatus.ACCEPTED) return Disposition.LATE;
        return switch (hire.getExtraFeeStatus()) {
            case UNPAID -> Disposition.APPLIED;
            case PAID -> Disposition.DUPLICATE;
            case NONE, REFUNDED -> Disposition.LATE;
        };
    }

    /** Capture runner: capture se theek pehle dobara check ki payment abhi bhi apply hone layak hai */
    public boolean isStillCapturable(Payment p) {
        if (p.getHireId() != null) {
            HireRequest h = hireRepo.findById(p.getHireId()).orElse(null);
            if (h == null) return false;
            return evaluate(h.getOrder(), h, p.getAmountPaise() == h.getExtraFeePaise()
                    && Money.CURRENCY.equals(p.getCurrency())) == Disposition.APPLIED;
        }
        PlanOrder o = orderRepo.findById(p.getOrderId()).orElse(null);
        if (o == null) return false;
        return evaluate(o, null, p.getAmountPaise() == o.getAmountPaise()
                && Money.CURRENCY.equals(p.getCurrency())) == Disposition.APPLIED;
    }

    private void apply(PlanOrder order, HireRequest hire, Payment pay) {
        Instant now = Instant.now();
        User u = order.getShop().getUser();
        if (hire == null) {
            order.setStatus(OrderStatus.ACTIVE);
            order.setPaidAt(now);
            order.setPaymentMethod(PaymentMethod.RAZORPAY);
            order.setPaidPaymentId(pay.getId());
            events.publishEvent(new PaymentEvents.OrderPaid(u.getEmail(), u.getName(), order.getPlanName(),
                    pay.getAmountPaise(), pay.getRazorpayPaymentId(), order.getId()));
        } else {
            hire.setExtraFeeStatus(ExtraFeeStatus.PAID);
            hire.setExtraFeePaymentId(pay.getId());
            hire.setExtraFeePaidAt(now);
            events.publishEvent(new PaymentEvents.OrderPaid(u.getEmail(), u.getName(),
                    "Extra fee (doosri city ke influencer ke liye)", pay.getAmountPaise(),
                    pay.getRazorpayPaymentId(), order.getId()));
        }
    }

    private void queueAutoRefund(Payment pay, RefundReason reason, String note) {
        if (refundService.refundable(pay) > 0) {
            refundService.queue(pay, refundService.refundable(pay), reason, note, null);
        }
    }

    // ------------------------------------------------------------------ refund se business effects

    /** Poora refund hone par: caller ne order/hire row lock ki hui ho */
    private void onFullRefund(PlanOrder order, HireRequest hire) {
        if (hire == null) {
            if (order.getStatus() == OrderStatus.ACTIVE) cascadeOrderRefunded(order);
        } else {
            markExtraFeeRefunded(hire);
        }
    }

    /** Plan order refund: order REFUNDED, uske active hires cancel, unki paid extra fee ka refund queue */
    public void cascadeOrderRefunded(PlanOrder order) {
        Instant now = Instant.now();
        order.setStatus(OrderStatus.REFUNDED);
        for (HireRequest h : hireRepo.findActiveByOrder(order.getId(), HireStatus.COUNTED)) {
            HireRequest hl = hireRepo.findByIdForUpdate(h.getId()).orElse(h);
            boolean paid = hl.getExtraFeeStatus() == ExtraFeeStatus.PAID && hl.getExtraFeePaymentId() != null;
            hl.setStatus(HireStatus.CANCELLED);
            hl.setDecisionReason("Plan order refund ho gaya");
            hl.setDecidedAt(now);
            if (paid) {
                Payment hp = payRepo.findByIdForUpdate(hl.getExtraFeePaymentId()).orElse(null);
                if (hp != null) queueAutoRefund(hp, RefundReason.AUTO_ORDER_REFUNDED, "Plan order refund hua");
                hl.setExtraFeeStatus(ExtraFeeStatus.REFUNDED);
            } else if (hl.getExtraFeeStatus() == ExtraFeeStatus.UNPAID) {
                hl.setExtraFeeStatus(ExtraFeeStatus.NONE);
            }
        }
    }

    public void markExtraFeeRefunded(HireRequest hire) {
        if (hire.getExtraFeeStatus() != ExtraFeeStatus.PAID) return;
        hire.setExtraFeeStatus(ExtraFeeStatus.REFUNDED);
        if (hire.getStatus() == HireStatus.ACCEPTED) {
            hire.setStatus(HireStatus.CANCELLED);
            hire.setDecisionReason("Extra fee refund ho gayi");
            hire.setDecidedAt(Instant.now());
        }
    }

    // ------------------------------------------------------------------ helpers

    private void alert(String subject, String body) {
        log.error("PAYMENT ALERT: {} | {}", subject, body);
        events.publishEvent(new PaymentEvents.AdminAlert(subject, body));
    }

    private static String trunc(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
