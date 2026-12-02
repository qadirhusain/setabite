package com.setabite.backend.payment.service;

import com.setabite.backend.hiring.entity.PlanOrder;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.payment.util.Money;
import com.setabite.backend.payment.dto.PaymentDtos.*;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.payment.entity.Payment;
import com.setabite.backend.payment.entity.PaymentRefund;
import com.setabite.backend.payment.entity.WebhookEvent;
import com.setabite.backend.payment.enums.Disposition;
import com.setabite.backend.payment.enums.PaymentStatus;
import com.setabite.backend.payment.enums.RefundStatus;
import com.setabite.backend.payment.enums.WebhookStatus;
import com.setabite.backend.payment.repository.PaymentRefundRepository;
import com.setabite.backend.payment.repository.PaymentRepository;
import com.setabite.backend.payment.repository.WebhookEventRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read-only views: shopkeeper ki payment history aur admin ka support/debug screen */
@Service
@Transactional(readOnly = true)
public class PaymentQueryService {

    private final PaymentRepository payRepo;
    private final PaymentRefundRepository refundRepo;
    private final PlanOrderRepository orderRepo;
    private final WebhookEventRepository webhookRepo;

    public PaymentQueryService(PaymentRepository payRepo, PaymentRefundRepository refundRepo,
                               PlanOrderRepository orderRepo, WebhookEventRepository webhookRepo) {
        this.payRepo = payRepo;
        this.refundRepo = refundRepo;
        this.orderRepo = orderRepo;
        this.webhookRepo = webhookRepo;
    }

    // ---------------------------------------------------------------- shopkeeper

    public List<PaymentView> mine(UUID userId) {
        List<Payment> ps = payRepo.findMine(userId).stream()
                .filter(p -> p.getStatus() != PaymentStatus.FAILED) // failed attempts history mein nahi dikhate
                .toList();
        Map<UUID, List<PaymentRefund>> refunds = refundsByPayment(ps);
        return ps.stream().map(p -> new PaymentView(p.getId(), p.getPurpose(), p.getOrderId(), p.getHireId(),
                        p.getRazorpayPaymentId(), Money.toRupees(p.getAmountPaise()), p.getCurrency(), p.getMethod(),
                        p.getStatus(), Money.toRupees(p.getAmountRefundedPaise()), p.getCreatedAt(),
                        refunds.getOrDefault(p.getId(), List.of()).stream()
                                .filter(r -> r.getStatus() != RefundStatus.FAILED && r.getStatus() != RefundStatus.GAVE_UP)
                                .map(r -> new MyRefundView(Money.toRupees(r.getAmountPaise()), r.getStatus(), r.getCreatedAt()))
                                .toList()))
                .toList();
    }

    // ---------------------------------------------------------------- admin

    public Page<AdminPaymentView> adminList(PaymentStatus status, Disposition disposition, Pageable pageable) {
        Page<Payment> page;
        if (disposition != null) page = payRepo.findByDisposition(disposition, pageable);
        else if (status != null) page = payRepo.findByStatus(status, pageable);
        else page = payRepo.findAll(pageable);
        Map<UUID, List<PaymentRefund>> refunds = refundsByPayment(page.getContent());
        return page.map(p -> adminView(p, refunds.getOrDefault(p.getId(), List.of())));
    }

    /** Support: "paisa kat gaya, plan nahi mila": ek order ke saare payments + refunds */
    public List<AdminPaymentView> adminByOrder(UUID orderId) {
        List<Payment> ps = payRepo.findByOrderIdOrderByCreatedAtAsc(orderId);
        Map<UUID, List<PaymentRefund>> refunds = refundsByPayment(ps);
        return ps.stream().map(p -> adminView(p, refunds.getOrDefault(p.getId(), List.of()))).toList();
    }

    public AdminPaymentView adminDetail(UUID paymentId) {
        Payment p = payRepo.findById(paymentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Payment nahi mila"));
        return adminView(p, refundRepo.findByPaymentIdOrderByCreatedAtAsc(p.getId()));
    }

    public Page<RefundView> adminRefunds(RefundStatus status, Pageable pageable) {
        Page<PaymentRefund> page = status == null ? refundRepo.findAll(pageable) : refundRepo.findByStatus(status, pageable);
        return page.map(PaymentQueryService::refundView);
    }

    public Page<WebhookEventView> adminWebhooks(WebhookStatus status, Pageable pageable) {
        Page<WebhookEvent> page = status == null ? webhookRepo.findAll(pageable) : webhookRepo.findByStatus(status, pageable);
        return page.map(e -> new WebhookEventView(e.getId(), e.getEventId(), e.getEventType(), e.getStatus(),
                e.getAttempts(), e.getLastError(), e.getReceivedAt(), e.getProcessedAt()));
    }

    // ---------------------------------------------------------------- helpers

    private Map<UUID, List<PaymentRefund>> refundsByPayment(Collection<Payment> ps) {
        Map<UUID, List<PaymentRefund>> out = new HashMap<>();
        if (ps.isEmpty()) return out;
        List<UUID> ids = new ArrayList<>(ps.size());
        for (Payment p : ps) ids.add(p.getId());
        for (PaymentRefund r : refundRepo.findByPaymentIdInOrderByCreatedAtAsc(ids)) {
            out.computeIfAbsent(r.getPaymentId(), k -> new ArrayList<>()).add(r);
        }
        return out;
    }

    private AdminPaymentView adminView(Payment p, List<PaymentRefund> refunds) {
        PlanOrder o = orderRepo.findById(p.getOrderId()).orElse(null);
        String shop = o == null ? null : o.getShop().getShopName();
        String email = o == null ? null : o.getShop().getUser().getEmail();
        return new AdminPaymentView(p.getId(), p.getPurpose(), p.getOrderId(), p.getHireId(),
                p.getRazorpayPaymentId(), p.getRazorpayOrderId(), Money.toRupees(p.getAmountPaise()),
                p.getCurrency(), p.getMethod(), p.getStatus(), Money.toRupees(p.getAmountRefundedPaise()),
                p.getDisposition(), p.getErrorCode(), p.getErrorDescription(), p.getDisputeStatus(),
                p.isCapturePending(), p.getLastError(), shop, email, p.getCapturedAt(), p.getCreatedAt(),
                refunds.stream().map(PaymentQueryService::refundView).toList());
    }

    private static RefundView refundView(PaymentRefund r) {
        return new RefundView(r.getId(), r.getPaymentId(), r.getRazorpayRefundId(),
                Money.toRupees(r.getAmountPaise()), r.getReason(), r.getStatus(), r.getNote(),
                r.getLastError(), r.getAttempts(), r.getCreatedAt(), r.getUpdatedAt());
    }
}
