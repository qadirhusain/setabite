package com.setabite.backend.payment.controller;

import com.setabite.backend.payment.dto.PaymentDtos.*;
import com.setabite.backend.payment.enums.Disposition;
import com.setabite.backend.payment.enums.PaymentStatus;
import com.setabite.backend.payment.enums.RefundStatus;
import com.setabite.backend.payment.enums.WebhookStatus;
import com.setabite.backend.payment.service.AdminPaymentService;
import com.setabite.backend.payment.service.PaymentQueryService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Admin payment panel: payments list, support lookup, refunds, webhook inbox.
 * Literal paths (/refunds, /webhooks, /orders/...) {id} wale path se pehle match hote hain.
 */
@RestController
@RequestMapping("/api/admin/payments")
@PreAuthorize("hasRole('ADMIN')")
public class PaymentAdminController {

    private final PaymentQueryService query;
    private final AdminPaymentService admin;

    public PaymentAdminController(PaymentQueryService query, AdminPaymentService admin) {
        this.query = query;
        this.admin = admin;
    }

    // GET /api/admin/payments?status=CAPTURED&disposition=AMOUNT_MISMATCH&page=0&size=20
    @GetMapping
    public Page<AdminPaymentView> list(
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) Disposition disposition,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return query.adminList(status, disposition,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 50), Sort.by("createdAt").descending()));
    }

    /** Support: "paisa kat gaya, plan nahi mila": order ke saare payments, refunds ke saath */
    @GetMapping("/orders/{orderId}")
    public List<AdminPaymentView> byOrder(@PathVariable UUID orderId) {
        return query.adminByOrder(orderId);
    }

    @GetMapping("/{paymentId}")
    public AdminPaymentView detail(@PathVariable UUID paymentId) {
        return query.adminDetail(paymentId);
    }

    @PostMapping("/{paymentId}/refund")
    public RefundView refund(@PathVariable UUID paymentId, @Valid @RequestBody RefundRequest req,
                             Authentication auth) {
        return admin.refund(paymentId, req.amount(), req.note().trim(), (UUID) auth.getPrincipal());
    }

    @PostMapping("/{paymentId}/resync")
    public AdminPaymentView resync(@PathVariable UUID paymentId) {
        return admin.resync(paymentId);
    }

    // ---------- refunds ----------
    @GetMapping("/refunds")
    public Page<RefundView> refunds(
            @RequestParam(required = false) RefundStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return query.adminRefunds(status,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 50), Sort.by("createdAt").descending()));
    }

    @PostMapping("/refunds/{refundId}/retry")
    public RefundView retryRefund(@PathVariable UUID refundId) {
        return admin.retryRefund(refundId);
    }

    // ---------- webhook inbox ----------
    // GET /api/admin/payments/webhooks?status=DEAD
    @GetMapping("/webhooks")
    public Page<WebhookEventView> webhooks(
            @RequestParam(required = false) WebhookStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return query.adminWebhooks(status,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 50), Sort.by("receivedAt").descending()));
    }

    @PostMapping("/webhooks/{eventId}/retry")
    public WebhookEventView retryWebhook(@PathVariable UUID eventId) {
        return admin.retryWebhook(eventId);
    }
}
