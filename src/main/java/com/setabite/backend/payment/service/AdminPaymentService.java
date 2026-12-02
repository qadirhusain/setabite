package com.setabite.backend.payment.service;

import com.setabite.backend.hiring.entity.HireRequest;
import com.setabite.backend.hiring.entity.PlanOrder;
import com.setabite.backend.hiring.enums.OrderStatus;
import com.setabite.backend.hiring.repository.HireRequestRepository;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.payment.util.Money;
import com.setabite.backend.payment.dto.PaymentDtos.*;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.payment.entity.Payment;
import com.setabite.backend.payment.entity.PaymentRefund;
import com.setabite.backend.payment.entity.WebhookEvent;
import com.setabite.backend.payment.enums.Disposition;
import com.setabite.backend.payment.enums.RefundReason;
import com.setabite.backend.payment.enums.RefundStatus;
import com.setabite.backend.payment.enums.WebhookStatus;
import com.setabite.backend.payment.event.PaymentEvents;
import com.setabite.backend.payment.razorpay.RazorpayException;
import com.setabite.backend.payment.razorpay.RazorpayProps;
import com.setabite.backend.payment.repository.PaymentRefundRepository;
import com.setabite.backend.payment.repository.PaymentRepository;
import com.setabite.backend.payment.repository.WebhookEventRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Admin ke mutating actions: refund, retry, resync, webhook replay */
@Service
public class AdminPaymentService {

    private final PaymentRepository payRepo;
    private final PaymentRefundRepository refundRepo;
    private final WebhookEventRepository webhookRepo;
    private final PlanOrderRepository orderRepo;
    private final HireRequestRepository hireRepo;
    private final PaymentActionRunner.RefundService refundService;
    private final PaymentSyncService sync;
    private final PaymentQueryService query;
    private final RazorpayProps props;
    private final ApplicationEventPublisher events;

    public AdminPaymentService(PaymentRepository payRepo, PaymentRefundRepository refundRepo,
                               WebhookEventRepository webhookRepo, PlanOrderRepository orderRepo,
                               HireRequestRepository hireRepo, PaymentActionRunner.RefundService refundService,
                               PaymentSyncService sync, PaymentQueryService query, RazorpayProps props,
                               ApplicationEventPublisher events) {
        this.payRepo = payRepo;
        this.refundRepo = refundRepo;
        this.webhookRepo = webhookRepo;
        this.orderRepo = orderRepo;
        this.hireRepo = hireRepo;
        this.refundService = refundService;
        this.sync = sync;
        this.query = query;
        this.props = props;
        this.events = events;
    }

    /**
     * Admin refund. amount null = jitna baaki hai poora. Poora refund ho raha ho to business effect abhi lagta hai
     * (order REFUNDED, hires cancel), paisa Razorpay se baad mein jaata hai.
     */
    @Transactional
    public RefundView refund(UUID paymentId, BigDecimal amountRupees, String note, UUID adminId) {
        if (!props.isEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Razorpay enabled nahi hai");
        }
        Payment p0 = payRepo.findById(paymentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Payment nahi mila"));

        // Lock order: order|hire -> payment (PaymentSyncService jaisa hi, deadlock se bachne ke liye)
        PlanOrder order = null;
        HireRequest hire = null;
        if (p0.getHireId() != null) {
            hire = hireRepo.findByIdForUpdate(p0.getHireId()).orElse(null);
        } else {
            order = orderRepo.findByIdForUpdate(p0.getOrderId()).orElse(null);
        }
        Payment p = payRepo.findByIdForUpdate(paymentId).orElseThrow();

        long remaining = refundService.refundable(p);
        long paise = amountRupees == null ? remaining : Money.toPaise(amountRupees);
        if (paise != remaining && paise < Money.MIN_PAISE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Refund amount kam se kam Rs. 1 hona chahiye");
        }
        // paise == remaining matlab ab payment ka poora amount wapas ja raha hai
        boolean wholeAmountReturned = paise == remaining;
        PaymentRefund r = refundService.queue(p, paise, RefundReason.ADMIN, note, adminId);

        if (wholeAmountReturned && p.getDisposition() == Disposition.APPLIED) {
            if (order != null && order.getStatus() == OrderStatus.ACTIVE) {
                sync.cascadeOrderRefunded(order);
            } else if (hire != null) {
                sync.markExtraFeeRefunded(hire);
            }
        }
        return toView(r);
    }

    private RefundView toView(PaymentRefund r) {
        return new RefundView(r.getId(), r.getPaymentId(), r.getRazorpayRefundId(),
                Money.toRupees(r.getAmountPaise()), r.getReason(), r.getStatus(), r.getNote(),
                r.getLastError(), r.getAttempts(), r.getCreatedAt(), r.getUpdatedAt());
    }

    /** FAILED / GAVE_UP refund ko dobara queue mein daalo */
    @Transactional
    public RefundView retryRefund(UUID refundId) {
        PaymentRefund r = refundRepo.findById(refundId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Refund nahi mila"));
        if (r.getStatus() != RefundStatus.FAILED && r.getStatus() != RefundStatus.GAVE_UP) {
            throw new ApiException(HttpStatus.CONFLICT, "Sirf FAILED/GAVE_UP refund retry ho sakta hai");
        }
        Payment p = payRepo.findByIdForUpdate(r.getPaymentId()).orElseThrow();
        // Is refund ko hata ke baaki amount mein fit hona chahiye (over-refund se bachav)
        long others = Math.max(p.getAmountRefundedPaise(),
                refundRepo.sumByPaymentAndStatuses(p.getId(), RefundStatus.COMMITTED));
        if (others + r.getAmountPaise() > p.getAmountPaise()) {
            throw new ApiException(HttpStatus.CONFLICT, "Is refund ke liye ab itna amount refundable nahi bacha");
        }
        r.setStatus(RefundStatus.PENDING);
        r.setAttempts(0);
        r.setNextAttemptAt(Instant.now());
        r.setLastError(null);
        events.publishEvent(new PaymentEvents.ActionsQueued());
        return toView(r);
    }

    /** Support tool: Razorpay se payment dobara fetch karke sync (webhook miss hua ho to) */
    public AdminPaymentView resync(UUID paymentId) {
        if (!props.isEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Razorpay enabled nahi hai");
        }
        Payment p = payRepo.findById(paymentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Payment nahi mila"));
        try {
            sync.syncFromRazorpay(p.getRazorpayPaymentId());
        } catch (RazorpayException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Razorpay se payment nahi mil paya: " + e.getMessage());
        }
        return query.adminDetail(paymentId);
    }

    /** FAILED/DEAD webhook event ko dobara process karne ke liye */
    @Transactional
    public WebhookEventView retryWebhook(UUID eventId) {
        WebhookEvent e = webhookRepo.findById(eventId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Event nahi mila"));
        if (e.getStatus() != WebhookStatus.FAILED && e.getStatus() != WebhookStatus.DEAD) {
            throw new ApiException(HttpStatus.CONFLICT, "Sirf FAILED/DEAD event retry ho sakta hai");
        }
        e.setStatus(WebhookStatus.RECEIVED);
        e.setAttempts(0);
        e.setNextAttemptAt(Instant.now());
        e.setLastError(null);
        return new WebhookEventView(e.getId(), e.getEventId(), e.getEventType(), e.getStatus(),
                e.getAttempts(), e.getLastError(), e.getReceivedAt(), e.getProcessedAt());
    }
}
