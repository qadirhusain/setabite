package com.setabite.backend.payment.service;

import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.payment.entity.Payment;
import com.setabite.backend.payment.entity.PaymentRefund;
import com.setabite.backend.payment.entity.WebhookEvent;
import com.setabite.backend.payment.enums.RefundStatus;
import com.setabite.backend.payment.enums.WebhookStatus;
import com.setabite.backend.payment.event.PaymentEvents;
import com.setabite.backend.payment.razorpay.RazorpayClient;
import com.setabite.backend.payment.repository.PaymentRefundRepository;
import com.setabite.backend.payment.repository.PaymentRepository;
import com.setabite.backend.payment.repository.WebhookEventRepository;
import com.setabite.backend.payment.util.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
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
 * Inbox se events process karta hai. Har event ek transaction mein: business changes + event ka PROCESSED mark
 * saath commit hote hain. Fail hua to rollback, phir FAILED + exponential backoff (12 koshish ke baad DEAD + admin alert).
 */
@Service
public class WebhookProcessor {

    private static final Logger log = LoggerFactory.getLogger(WebhookProcessor.class);
    private static final int MAX_ATTEMPTS = 12;
    /** Unknown razorpay order par itne retry ke baad chhod do (shayad kisi aur app ka event hai) */
    private static final int UNKNOWN_ORDER_GIVE_UP = 5;

    private final WebhookEventRepository repo;
    private final PaymentSyncService sync;
    private final PaymentRefundRepository refundRepo;
    private final PaymentRepository payRepo;
    private final PlanOrderRepository orderRepo;
    private final RefundService refundService;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public WebhookProcessor(WebhookEventRepository repo, PaymentSyncService sync,
                            PaymentRefundRepository refundRepo, PaymentRepository payRepo,
                            PlanOrderRepository orderRepo, RefundService refundService,
                            ApplicationEventPublisher events, PlatformTransactionManager ptm) {
        this.repo = repo;
        this.sync = sync;
        this.refundRepo = refundRepo;
        this.payRepo = payRepo;
        this.orderRepo = orderRepo;
        this.refundService = refundService;
        this.events = events;
        this.tx = new TransactionTemplate(ptm);
    }

    @Async
    public void processAsync(UUID id) {
        process(id);
    }

    public void process(UUID id) {
        try {
            tx.executeWithoutResult(s -> handle(id));
        } catch (RuntimeException e) {
            markFailed(id, e);
        }
    }

    /** Scheduler: RECEIVED/FAILED jinka time aa gaya */
    public void retryDue() {
        Instant now = Instant.now();
        List<UUID> ids = repo.findRetryableIds(List.of(WebhookStatus.RECEIVED, WebhookStatus.FAILED),
                WebhookStatus.PROCESSING, now, now.minus(Duration.ofMinutes(10)), PageRequest.of(0, 50));
        for (UUID id : ids) {
            process(id);
        }
    }

    public int cleanupOld() {
        return repo.deleteOld(List.of(WebhookStatus.PROCESSED, WebhookStatus.IGNORED),
                Instant.now().minus(Duration.ofDays(90)));
    }

    // ------------------------------------------------------------------ handling

    private void handle(UUID id) {
        // skip locked: multi-instance mein doosra instance wahi event nahi uthayega
        WebhookEvent ev = repo.lockSkipLocked(id).orElse(null);
        if (ev == null) return;
        if (ev.getStatus() == WebhookStatus.PROCESSED || ev.getStatus() == WebhookStatus.IGNORED
                || ev.getStatus() == WebhookStatus.DEAD) {
            return;
        }
        Map<String, Object> root = Json.parse(ev.getPayload());
        Map<String, Object> payload = Json.obj(root, "payload");

        boolean handled = dispatch(ev, ev.getEventType(), payload);
        ev.setStatus(handled ? WebhookStatus.PROCESSED : WebhookStatus.IGNORED);
        ev.setProcessedAt(Instant.now());
        ev.setNextAttemptAt(null);
        if (handled) ev.setLastError(null);
    }

    private boolean dispatch(WebhookEvent ev, String type, Map<String, Object> payload) {
        switch (type) {
            case "payment.authorized", "payment.captured", "payment.failed", "order.paid" -> {
                return handlePayment(ev, payload);
            }
            default -> {
                if (type.startsWith("refund.")) return handleRefund(payload);
                if (type.startsWith("payment.dispute.")) return handleDispute(type, payload);
                return false;
            }
        }
    }

    private boolean handlePayment(WebhookEvent ev, Map<String, Object> payload) {
        Map<String, Object> entity = Json.obj(Json.obj(payload, "payment"), "entity");
        if (entity == null) return false;
        PaymentSyncService.Result r = sync.sync(RazorpayClient.parsePayment(entity));
        if (r == PaymentSyncService.Result.UNKNOWN_ORDER) {
            if (ev.getAttempts() >= UNKNOWN_ORDER_GIVE_UP) {
                ev.setLastError("Razorpay order hamare DB mein nahi mila (ignore kiya)");
                return false;
            }
            // Webhook DB commit se pehle aa gaya ho sakta hai: retry karo
            throw new IllegalStateException("Razorpay order abhi DB mein nahi mila, retry hoga");
        }
        return r != PaymentSyncService.Result.IGNORED;
    }

    private boolean handleRefund(Map<String, Object> payload) {
        Map<String, Object> re = Json.obj(Json.obj(payload, "refund"), "entity");
        Map<String, Object> pe = Json.obj(Json.obj(payload, "payment"), "entity");
        if (re != null) updateOurRefund(re);
        if (pe != null) {
            // payment ka amount_refunded update hota hai; poora refund ho to order/hire par asar (cascade)
            sync.sync(RazorpayClient.parsePayment(pe));
        }
        return re != null || pe != null;
    }

    private void updateOurRefund(Map<String, Object> re) {
        String rid = Json.str(re, "id");
        String st = Json.str(re, "status");
        String rowId = Json.str(Json.obj(re, "notes"), "refund_row_id");

        PaymentRefund r = rid == null ? null : refundRepo.findByRazorpayRefundId(rid).orElse(null);
        if (r == null && rowId != null) {
            try {
                r = refundRepo.findById(UUID.fromString(rowId)).orElse(null);
            } catch (IllegalArgumentException ignored) {
                // notes mein galat id: ignore
            }
            if (r != null && r.getRazorpayRefundId() == null) r.setRazorpayRefundId(rid);
        }
        if (r == null) return; // Razorpay dashboard se hua refund: sirf payment sync hoga
        if (r.getStatus() == RefundStatus.PROCESSED) return;

        RefundStatus target = switch (st == null ? "" : st) {
            case "processed" -> RefundStatus.PROCESSED;
            case "failed" -> RefundStatus.FAILED;
            default -> RefundStatus.CREATED;
        };
        r.setStatus(target);
        r.setNextAttemptAt(null); // ab hamara runner dobara refund nahi bhejega
        if (target == RefundStatus.FAILED) {
            r.setLastError("Razorpay ne refund fail kar diya");
            alert("Razorpay refund FAILED",
                    "Refund " + r.getId() + " (Razorpay " + rid + ") fail hua. Admin panel se dekhein/retry karein.");
        } else if (target == RefundStatus.PROCESSED) {
            r.setLastError(null);
            refundService.notifyProcessed(r);
        }
    }

    /**
     * Dispute events ke naam/shape docs se verify nahi hue, isliye defensively parse karte hain:
     * sirf record + admin alert, koi automatic paisa-action nahi.
     */
    private boolean handleDispute(String type, Map<String, Object> payload) {
        Map<String, Object> de = Json.obj(Json.obj(payload, "dispute"), "entity");
        if (de == null) return false;
        String rzpPaymentId = Json.str(de, "payment_id");
        String st = Json.str(de, "status");
        Payment p = rzpPaymentId == null ? null : payRepo.findByRazorpayPaymentId(rzpPaymentId).orElse(null);
        if (p == null) return false;
        p.setDisputeStatus(st == null ? type : (st.length() > 40 ? st.substring(0, 40) : st));
        alert("Razorpay dispute: " + type,
                "Payment " + rzpPaymentId + " par dispute (" + st + "). Razorpay dashboard mein evidence dein.");
        return true;
    }

    // ------------------------------------------------------------------ failure

    private void markFailed(UUID id, RuntimeException e) {
        log.warn("Webhook event {} process nahi hua: {}", id, e.toString());
        try {
            tx.executeWithoutResult(s -> repo.findById(id).ifPresent(ev -> {
                if (ev.getStatus() == WebhookStatus.PROCESSED || ev.getStatus() == WebhookStatus.IGNORED) return;
                int attempts = ev.getAttempts() + 1;
                ev.setAttempts(attempts);
                String msg = e.getClass().getSimpleName() + ": " + e.getMessage();
                ev.setLastError(msg.length() > 500 ? msg.substring(0, 500) : msg);
                if (attempts >= MAX_ATTEMPTS) {
                    ev.setStatus(WebhookStatus.DEAD);
                    ev.setNextAttemptAt(null);
                    alert("Razorpay webhook DEAD",
                            "Event " + ev.getEventId() + " (" + ev.getEventType() + ") " + MAX_ATTEMPTS
                                    + " koshish ke baad bhi process nahi hua. Admin panel se dekhein: " + ev.getLastError());
                } else {
                    long delay = Math.min(3600L, 10L << Math.min(attempts, 10));
                    ev.setStatus(WebhookStatus.FAILED);
                    ev.setNextAttemptAt(Instant.now().plusSeconds(delay));
                }
            }));
        } catch (RuntimeException ex) {
            log.error("Webhook failure mark karte waqt bhi error: {}", ex.toString());
        }
    }

    private void alert(String subject, String body) {
        log.error("PAYMENT ALERT: {} | {}", subject, body);
        events.publishEvent(new PaymentEvents.AdminAlert(subject, body));
    }
}
