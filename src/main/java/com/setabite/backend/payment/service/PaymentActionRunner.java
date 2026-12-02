package com.setabite.backend.payment.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.hiring.entity.PlanOrder;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.payment.util.Json;
import com.setabite.backend.payment.util.Money;
import com.setabite.backend.payment.razorpay.RazorpayClient;
import com.setabite.backend.payment.razorpay.RazorpayClient.RzpPayment;
import com.setabite.backend.payment.razorpay.RazorpayClient.RzpRefund;
import com.setabite.backend.payment.entity.Payment;
import com.setabite.backend.payment.entity.PaymentRefund;
import com.setabite.backend.payment.entity.WebhookEvent;
import com.setabite.backend.payment.enums.PaymentStatus;
import com.setabite.backend.payment.enums.RefundReason;
import com.setabite.backend.payment.enums.RefundStatus;
import com.setabite.backend.payment.enums.WebhookStatus;
import com.setabite.backend.payment.event.PaymentEvents;
import com.setabite.backend.payment.razorpay.RazorpayException;
import com.setabite.backend.payment.razorpay.RazorpayProps;
import com.setabite.backend.payment.repository.PaymentRefundRepository;
import com.setabite.backend.payment.repository.PaymentRepository;
import com.setabite.backend.payment.repository.WebhookEventRepository;
import com.setabite.backend.user.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Razorpay ko jaane wale actions: authorized payment capture, aur refunds.
 * <p>
 * Pattern (har action): 1) chhoti transaction mein row "lease" karo (skip locked, attempts++, next time aage),
 * 2) transaction ke BAHAR HTTP call, 3) result alag transaction mein save. Isse DB lock HTTP ke dauran nahi rehta
 * aur crash hone par lease expire hote hi dobara try hota hai.
 */
@Service
public class PaymentActionRunner {

    private static final Logger log = LoggerFactory.getLogger(PaymentActionRunner.class);
    private static final int MAX_CAPTURE_ATTEMPTS = 6;
    private static final int MAX_REFUND_ATTEMPTS = 8;
    private static final int BATCH = 20;

    private record CaptureLease(String razorpayPaymentId, long amountPaise, int attempts) {}

    private record RefundLease(UUID refundId, String razorpayPaymentId, long amountPaise, int attempts, RefundReason reason) {}

    private final PaymentRepository payRepo;
    private final PaymentRefundRepository refundRepo;
    private final RazorpayClient client;
    private final RazorpayProps props;
    private final PaymentSyncService sync;
    private final RefundService refundService;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public PaymentActionRunner(PaymentRepository payRepo, PaymentRefundRepository refundRepo,
                               RazorpayClient client, RazorpayProps props, PaymentSyncService sync,
                               RefundService refundService, ApplicationEventPublisher events,
                               PlatformTransactionManager ptm) {
        this.payRepo = payRepo;
        this.refundRepo = refundRepo;
        this.client = client;
        this.props = props;
        this.sync = sync;
        this.refundService = refundService;
        this.events = events;
        this.tx = new TransactionTemplate(ptm);
    }

    /** Queue mein kuch aaya: turant chalao (scheduler 15 second mein bhi uthayega) */
    @Async
    public void kick() {
        runDueCaptures();
        runDueRefunds();
    }

    // ================================================================== capture

    public void runDueCaptures() {
        if (!props.isEnabled()) return;
        List<UUID> ids = payRepo.findDueCaptureIds(Instant.now(), PageRequest.of(0, BATCH));
        for (UUID id : ids) {
            try {
                captureOne(id);
            } catch (RuntimeException e) {
                log.error("Capture runner error for payment {}: {}", id, e.toString());
            }
        }
    }

    private void captureOne(UUID id) {
        CaptureLease lease = tx.execute(s -> {
            Payment p = payRepo.lockSkipLocked(id).orElse(null);
            Instant now = Instant.now();
            if (p == null || !p.isCapturePending() || p.getNextActionAt() == null || p.getNextActionAt().isAfter(now)) {
                return null;
            }
            if (p.getStatus() != PaymentStatus.AUTHORIZED) {
                p.setCapturePending(false); // already captured/failed
                return null;
            }
            if (!sync.isStillCapturable(p)) {
                // order beech mein expire/cancel/paid ho gaya: capture nahi, Razorpay auto-refund karega
                p.setCapturePending(false);
                p.setLastError("Capture skip: order ab payable nahi raha");
                return null;
            }
            p.setActionAttempts(p.getActionAttempts() + 1);
            p.setNextActionAt(now.plusSeconds(120)); // lease
            return new CaptureLease(p.getRazorpayPaymentId(), p.getAmountPaise(), p.getActionAttempts());
        });
        if (lease == null) return;

        try {
            RzpPayment captured = client.capture(lease.razorpayPaymentId(), lease.amountPaise());
            sync.sync(captured);
        } catch (RazorpayException e) {
            onCaptureError(id, lease, e);
        }
    }

    private void onCaptureError(UUID id, CaptureLease lease, RazorpayException e) {
        if (!e.isRetryable()) {
            // Shayad pehle hi captured hai (auto-capture ya double call): actual status dekh lo
            try {
                RzpPayment cur = client.fetchPayment(lease.razorpayPaymentId());
                sync.sync(cur);
                if ("captured".equals(cur.status()) || "refunded".equals(cur.status())) return;
            } catch (RazorpayException ignored) {
                // neeche fail record hoga
            }
            giveUpCapture(id, "Capture fail: " + e.getMessage());
            return;
        }
        if (lease.attempts() >= MAX_CAPTURE_ATTEMPTS) {
            giveUpCapture(id, "Capture " + MAX_CAPTURE_ATTEMPTS + " baar fail: " + e.getMessage());
            return;
        }
        tx.executeWithoutResult(s -> payRepo.findById(id).ifPresent(p -> {
            p.setNextActionAt(Instant.now().plusSeconds(backoffSeconds(lease.attempts())));
            p.setLastError(trunc(e.getMessage()));
        }));
    }

    private void giveUpCapture(UUID id, String msg) {
        tx.executeWithoutResult(s -> payRepo.findById(id).ifPresent(p -> {
            p.setCapturePending(false);
            p.setLastError(trunc(msg));
        }));
        alert("Razorpay capture fail", "Payment " + id + ": " + msg
                + ". Razorpay dashboard mein payment dekhein (uncaptured payment kuch din mein auto-refund hota hai).");
    }

    // ================================================================== refunds

    public void runDueRefunds() {
        if (!props.isEnabled()) return;
        List<UUID> ids = refundRepo.findDueIds(RefundStatus.PENDING, Instant.now(), PageRequest.of(0, BATCH));
        for (UUID id : ids) {
            try {
                refundOne(id);
            } catch (RuntimeException e) {
                log.error("Refund runner error for refund {}: {}", id, e.toString());
            }
        }
    }

    private void refundOne(UUID id) {
        RefundLease lease = tx.execute(s -> {
            PaymentRefund r = refundRepo.lockSkipLocked(id).orElse(null);
            Instant now = Instant.now();
            if (r == null || r.getStatus() != RefundStatus.PENDING
                    || r.getNextAttemptAt() == null || r.getNextAttemptAt().isAfter(now)) {
                return null;
            }
            Payment p = payRepo.findById(r.getPaymentId()).orElse(null);
            if (p == null) {
                r.setStatus(RefundStatus.FAILED);
                r.setLastError("Payment nahi mila");
                return null;
            }
            r.setAttempts(r.getAttempts() + 1);
            r.setNextAttemptAt(now.plusSeconds(300)); // lease
            return new RefundLease(r.getId(), p.getRazorpayPaymentId(), r.getAmountPaise(), r.getAttempts(), r.getReason());
        });
        if (lease == null) return;

        try {
            RzpRefund created = null;
            if (lease.attempts() > 1) {
                // Pichhli koshish ka jawab kho gaya ho sakta hai: Razorpay par hamari refund_row_id dhoondo, double refund nahi
                for (RzpRefund existing : client.listRefunds(lease.razorpayPaymentId())) {
                    if (lease.refundId().toString().equals(existing.refundRowId())) {
                        created = existing;
                        break;
                    }
                }
            }
            if (created == null) {
                created = client.refund(lease.razorpayPaymentId(), lease.amountPaise(), lease.refundId().toString(),
                        Map.of("refund_row_id", lease.refundId().toString(), "reason", lease.reason().name()));
            }
            RzpRefund done = created;
            tx.executeWithoutResult(s -> refundRepo.findById(id).ifPresent(r -> {
                if (r.getStatus() == RefundStatus.PROCESSED) return; // webhook pehle aa chuka
                r.setRazorpayRefundId(done.id());
                boolean processed = "processed".equals(done.status());
                r.setStatus(processed ? RefundStatus.PROCESSED : RefundStatus.CREATED);
                r.setNextAttemptAt(null);
                r.setLastError(null);
                if (processed) refundService.notifyProcessed(r);
            }));
            // payment ka refunded amount/status taaza karo (poora refund = order/hire par asar)
            try {
                sync.syncFromRazorpay(lease.razorpayPaymentId());
            } catch (RuntimeException e) {
                log.warn("Refund ke baad payment sync nahi hua (webhook/reconcile kar dega): {}", e.toString());
            }
        } catch (RazorpayException e) {
            onRefundError(id, lease, e);
        }
    }

    private void onRefundError(UUID id, RefundLease lease, RazorpayException e) {
        boolean retryable = e.isRetryable();
        boolean exhausted = lease.attempts() >= MAX_REFUND_ATTEMPTS;
        tx.executeWithoutResult(s -> refundRepo.findById(id).ifPresent(r -> {
            r.setLastError(trunc(e.getMessage()));
            if (retryable && !exhausted) {
                r.setNextAttemptAt(Instant.now().plusSeconds(backoffSeconds(lease.attempts())));
            } else {
                r.setStatus(retryable ? RefundStatus.GAVE_UP : RefundStatus.FAILED);
                r.setNextAttemptAt(null);
            }
        }));
        if (!retryable || exhausted) {
            alert("Razorpay refund fail", "Refund " + id + " nahi ho paya (" + (retryable ? "GAVE_UP" : "FAILED")
                    + "): " + e.getMessage() + ". Admin panel se dekhein/retry karein.");
        }
    }

    // ================================================================== helpers

    private static long backoffSeconds(int attempts) {
        return Math.min(1800L, 15L << Math.min(attempts, 7));
    }

    private void alert(String subject, String body) {
        log.error("PAYMENT ALERT: {} | {}", subject, body);
        events.publishEvent(new PaymentEvents.AdminAlert(subject, body));
    }

    private static String trunc(String s) {
        if (s == null) return null;
        return s.length() <= 500 ? s : s.substring(0, 500);
    }
}
