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
import com.setabite.backend.payment.dto.PaymentDtos.*;
import com.setabite.backend.payment.razorpay.RazorpayClient.RzpOrder;
import com.setabite.backend.payment.razorpay.RazorpayClient.RzpPayment;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.payment.entity.Payment;
import com.setabite.backend.payment.enums.Disposition;
import com.setabite.backend.payment.enums.PaymentPurpose;
import com.setabite.backend.payment.enums.PaymentStatus;
import com.setabite.backend.payment.razorpay.RazorpayException;
import com.setabite.backend.payment.razorpay.RazorpayProps;
import com.setabite.backend.payment.razorpay.RazorpaySignature;
import com.setabite.backend.payment.repository.PaymentRepository;
import com.setabite.backend.user.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Shopkeeper-facing payment flow: checkout shuru, browser callback verify, status poll.
 * <p>
 * Asli source of truth hamesha server hai (webhook / Razorpay API fetch). Browser callback sirf "jaldi dikhane" ke
 * liye hai: tab band ho, network jaye, ya callback kabhi fire na ho, tab bhi payment sahi se apply hota hai.
 */
@Service
public class PaymentCheckoutService {

    private static final Logger log = LoggerFactory.getLogger(PaymentCheckoutService.class);
    /** Status poll par har order ke liye Razorpay se itne second mein ek baar hi poochho */
    private static final Duration ON_DEMAND_RECONCILE_GAP = Duration.ofSeconds(10);

    private final RazorpayProps props;
    private final RazorpayClient client;
    private final PaymentSyncService sync;
    private final PlanOrderRepository orderRepo;
    private final HireRequestRepository hireRepo;
    private final PaymentRepository payRepo;
    private final TransactionTemplate tx;
    private final TransactionTemplate readTx;

    private record Target(UUID id, String razorpayOrderId) {}

    public PaymentCheckoutService(RazorpayProps props, RazorpayClient client, PaymentSyncService sync,
                                  PlanOrderRepository orderRepo, HireRequestRepository hireRepo,
                                  PaymentRepository payRepo, PlatformTransactionManager ptm) {
        this.props = props;
        this.client = client;
        this.sync = sync;
        this.orderRepo = orderRepo;
        this.hireRepo = hireRepo;
        this.payRepo = payRepo;
        this.tx = new TransactionTemplate(ptm);
        this.readTx = new TransactionTemplate(ptm);
        this.readTx.setReadOnly(true);
    }

    // ================================================================== checkout

    /** Checkout ke liye jo chahiye, short read-transaction mein nikala hua (lazy fields yahin resolve) */
    private record Prep(String razorpayOrderId, long amountPaise, String description,
                        String name, String email, UUID orderId, UUID hireId) {}

    /**
     * Razorpay HTTP call DB transaction/lock ke BAHAR hoti hai: Razorpay slow ya down ho to bhi DB connection pool
     * nahi bharta. Do tabs ek saath aayein to dono Razorpay order bana sakte hain, lekin DB mein pehla hi save hota
     * hai (row lock + null check) aur dono ko wahi milta hai. Doosra Razorpay order orphan rehta hai (kabhi pay nahi hota).
     */
    public CheckoutView checkoutOrder(UUID userId, UUID orderId) {
        requireEnabled();
        Prep prep = readTx.execute(s -> {
            PlanOrder o = orderRepo.findOwned(orderId, userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order nahi mila"));
            requireOrderPayable(o);
            User u = o.getShop().getUser();
            return new Prep(o.getRazorpayOrderId(), o.getAmountPaise(), o.getPlanName(),
                    u.getName(), u.getEmail(), o.getId(), null);
        });

        String rzpOrderId = prep.razorpayOrderId();
        if (rzpOrderId == null) {
            RzpOrder created = createOrFind(orderId.toString(), prep.amountPaise(),
                    Map.of("type", "PLAN", "order_id", orderId.toString()));
            rzpOrderId = tx.execute(s -> {
                PlanOrder o = orderRepo.findByIdForUpdate(orderId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order nahi mila"));
                requireOrderPayable(o); // is beech order cancel/expire/paid ho gaya ho sakta hai
                if (o.getRazorpayOrderId() == null) o.setRazorpayOrderId(created.id());
                return o.getRazorpayOrderId();
            });
        }
        return view(prep, rzpOrderId);
    }

    public CheckoutView checkoutHire(UUID userId, UUID hireId) {
        requireEnabled();
        Prep prep = readTx.execute(s -> {
            HireRequest h = hireRepo.findOwnedHire(hireId, userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Request nahi mili"));
            requireHirePayable(h);
            User u = h.getOrder().getShop().getUser();
            return new Prep(h.getRazorpayOrderId(), h.getExtraFeePaise(), "Extra fee (doosri city ke influencer)",
                    u.getName(), u.getEmail(), h.getOrder().getId(), h.getId());
        });

        String rzpOrderId = prep.razorpayOrderId();
        if (rzpOrderId == null) {
            UUID orderId = prep.orderId();
            RzpOrder created = createOrFind(hireId.toString(), prep.amountPaise(),
                    Map.of("type", "EXTRA_FEE", "hire_id", hireId.toString(), "order_id", orderId.toString()));
            rzpOrderId = tx.execute(s -> {
                HireRequest h = hireRepo.findByIdForUpdate(hireId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Request nahi mili"));
                requireHirePayable(h);
                if (h.getRazorpayOrderId() == null) h.setRazorpayOrderId(created.id());
                return h.getRazorpayOrderId();
            });
        }
        return view(prep, rzpOrderId);
    }

    private CheckoutView view(Prep p, String razorpayOrderId) {
        return new CheckoutView(props.getKeyId(), razorpayOrderId, p.amountPaise(), Money.CURRENCY,
                props.getCheckoutName(), p.description(), props.getCheckoutTimeoutSeconds(),
                p.name(), p.email(), p.orderId(), p.hireId());
    }

    private static void requireOrderPayable(PlanOrder o) {
        if (o.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ApiException(HttpStatus.CONFLICT,
                    o.getStatus() == OrderStatus.ACTIVE ? "Is order ka payment ho chuka hai"
                            : "Ye order ab payment ke liye open nahi hai (" + o.getStatus() + ")");
        }
        if (o.getExpiresAt() != null && !o.getExpiresAt().isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "Ye order expire ho gaya. Naya order banayein");
        }
        if (o.getAmountPaise() < Money.MIN_PAISE) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "Order ka amount online payment ke liye kam hai");
        }
    }

    private static void requireHirePayable(HireRequest h) {
        if (h.getStatus() != HireStatus.ACCEPTED || h.getExtraFeeStatus() != ExtraFeeStatus.UNPAID) {
            throw new ApiException(HttpStatus.CONFLICT,
                    h.getExtraFeeStatus() == ExtraFeeStatus.PAID ? "Extra fee pehle hi pay ho chuki hai"
                            : "Is request ki extra fee abhi pay nahi ho sakti");
        }
        if (h.getExtraFeePaise() < Money.MIN_PAISE) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "Extra fee online payment ke liye kam hai");
        }
    }

    /**
     * Razorpay order banata hai. Network timeout par order ban chuka ho sakta hai, isliye receipt se dhoondh kar
     * wahi reuse karte hain (duplicate Razorpay order nahi banta).
     */
    private RzpOrder createOrFind(String receipt, long amountPaise, Map<String, String> notes) {
        try {
            return client.createOrder(amountPaise, receipt, notes);
        } catch (RazorpayException e) {
            if (e.isRetryable()) {
                try {
                    Optional<RzpOrder> existing = client.findOrderByReceipt(receipt);
                    if (existing.isPresent() && existing.get().amount() == amountPaise) return existing.get();
                } catch (RazorpayException ignored) {
                    // neeche generic error
                }
            }
            log.error("Razorpay order create fail (receipt {}): {}", receipt, e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Payment gateway abhi available nahi hai. Thodi der baad dobara try karein");
        }
    }

    // ================================================================== verify (browser callback)

    public PayStatusView verifyOrder(UUID userId, UUID orderId, VerifyRequest req) {
        requireEnabled();
        Target t = readTx.execute(s -> orderRepo.findOwned(orderId, userId)
                .map(o -> new Target(o.getId(), o.getRazorpayOrderId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order nahi mila")));
        verifyAndSync(t, req, userId);
        return orderStatus(userId, orderId);
    }

    public PayStatusView verifyHire(UUID userId, UUID hireId, VerifyRequest req) {
        requireEnabled();
        Target t = readTx.execute(s -> hireRepo.findOwnedHire(hireId, userId)
                .map(h -> new Target(h.getId(), h.getRazorpayOrderId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Request nahi mili")));
        verifyAndSync(t, req, userId);
        return hireStatus(userId, hireId);
    }

    private void verifyAndSync(Target t, VerifyRequest req, UUID userId) {
        // Ye payment isi order ka hona chahiye (kisi aur ka order/payment chipkane se bachav)
        if (t.razorpayOrderId() == null || !t.razorpayOrderId().equals(req.razorpayOrderId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Payment is order ka nahi hai");
        }
        if (!RazorpaySignature.verifyCheckout(props.getKeySecret(), req.razorpayOrderId(),
                req.razorpayPaymentId(), req.razorpaySignature())) {
            log.warn("Checkout signature mismatch: user={} target={}", userId, t.id());
            throw new ApiException(HttpStatus.BAD_REQUEST, "Payment verify nahi ho paya");
        }
        try {
            RzpPayment p = client.fetchPayment(req.razorpayPaymentId());
            if (!t.razorpayOrderId().equals(p.orderId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Payment is order ka nahi hai");
            }
            sync.sync(p);
        } catch (RazorpayException e) {
            // Signature sahi hai, bas abhi confirm nahi kar paye: webhook/reconcile confirm kar dega.
            log.warn("Verify ke dauran Razorpay fetch fail (webhook confirm karega): {}", e.getMessage());
        }
    }

    // ================================================================== status (polling)

    public PayStatusView orderStatus(UUID userId, UUID orderId) {
        PlanOrder o = readTx.execute(s -> orderRepo.findOwned(orderId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order nahi mila")));

        if (props.isEnabled() && o.getStatus() == OrderStatus.PENDING_PAYMENT && o.getRazorpayOrderId() != null
                && isDue(o.getLastReconciledAt())) {
            // User tab band karke wapas aaya ho to bhi yahan se Razorpay se taaza status aa jata hai
            orderRepo.touchReconciled(o.getId(), Instant.now());
            reconcileQuietly(o.getRazorpayOrderId());
        }
        return readTx.execute(s -> buildOrderState(orderRepo.findById(orderId).orElseThrow()));
    }

    public PayStatusView hireStatus(UUID userId, UUID hireId) {
        HireRequest h = readTx.execute(s -> hireRepo.findOwnedHire(hireId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Request nahi mili")));

        if (props.isEnabled() && h.getExtraFeeStatus() == ExtraFeeStatus.UNPAID && h.getRazorpayOrderId() != null
                && isDue(h.getLastReconciledAt())) {
            hireRepo.touchReconciled(h.getId(), Instant.now());
            reconcileQuietly(h.getRazorpayOrderId());
        }
        // entity ko transaction ke andar dobara load karte hain (lazy order access ke liye)
        return readTx.execute(s -> buildHireState(hireRepo.findById(hireId).orElseThrow()));
    }

    private PayStatusView buildOrderState(PlanOrder o) {
        List<Payment> pays = payRepo.findByOrderIdOrderByCreatedAtAsc(o.getId()).stream()
                .filter(p -> p.getPurpose() == PaymentPurpose.PLAN).toList();
        Payment last = pays.isEmpty() ? null : pays.getLast();
        String st = o.getStatus().name();
        return switch (o.getStatus()) {
            case ACTIVE -> state(PayState.PAID, "Payment ho gaya. Aapka plan active hai", o.getId(), null, st);
            case CANCELLED -> state(PayState.CLOSED, "Ye order cancel ho chuka hai", o.getId(), null, st);
            case EXPIRED -> state(PayState.CLOSED,
                    "Ye order expire ho gaya. Agar paisa kata hai to wo apne aap wapas ho jayega", o.getId(), null, st);
            case REFUNDED -> state(PayState.CLOSED, "Is order ka paisa wapas kar diya gaya hai", o.getId(), null, st);
            case PENDING_PAYMENT -> pendingState(pays, last, o.getId(), null, st);
        };
    }

    private PayStatusView buildHireState(HireRequest h) {
        List<Payment> pays = payRepo.findByHireIdOrderByCreatedAtAsc(h.getId());
        Payment last = pays.isEmpty() ? null : pays.getLast();
        String st = h.getExtraFeeStatus().name();
        UUID orderId = h.getOrder().getId();
        return switch (h.getExtraFeeStatus()) {
            case PAID -> state(PayState.PAID, "Extra fee pay ho gayi", orderId, h.getId(), st);
            case REFUNDED -> state(PayState.CLOSED, "Extra fee wapas kar di gayi hai", orderId, h.getId(), st);
            case NONE -> state(PayState.CLOSED, "Is request par extra fee lagu nahi hai", orderId, h.getId(), st);
            case UNPAID -> pendingState(pays, last, orderId, h.getId(), st);
        };
    }

    /** Payment abhi tak apply nahi hua: user ko kya dikhana hai */
    private PayStatusView pendingState(List<Payment> pays, Payment last, UUID orderId, UUID hireId, String st) {
        boolean inFlight = pays.stream().anyMatch(p ->
                p.getStatus() == PaymentStatus.AUTHORIZED
                        || (p.getStatus().isCaptured() && p.getDisposition() == Disposition.PENDING));
        if (inFlight) {
            return state(PayState.PROCESSING,
                    "Aapka payment process ho raha hai. Page band na karein, kuch seconds mein confirm ho jayega",
                    orderId, hireId, st);
        }
        if (last != null && last.getStatus() == PaymentStatus.FAILED) {
            String why = last.getErrorDescription() == null ? "" : " (" + last.getErrorDescription() + ")";
            return state(PayState.FAILED, "Payment fail ho gaya" + why + ". Dobara try kar sakte hain",
                    orderId, hireId, st);
        }
        return state(PayState.PENDING, "Payment abhi baaki hai", orderId, hireId, st);
    }

    private static PayStatusView state(PayState s, String msg, UUID orderId, UUID hireId, String target) {
        return new PayStatusView(s, msg, orderId, hireId, target);
    }

    // ================================================================== helpers

    private void reconcileQuietly(String razorpayOrderId) {
        try {
            sync.reconcileRazorpayOrder(razorpayOrderId);
        } catch (RazorpayException e) {
            log.warn("On-demand reconcile fail (agle round mein): {}", e.getMessage());
        }
    }

    private static boolean isDue(Instant lastReconciledAt) {
        return lastReconciledAt == null || lastReconciledAt.isBefore(Instant.now().minus(ON_DEMAND_RECONCILE_GAP));
    }

    private void requireEnabled() {
        if (!props.isEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Online payment abhi available nahi hai");
        }
    }
}
