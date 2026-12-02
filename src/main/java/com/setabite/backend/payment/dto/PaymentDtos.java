package com.setabite.backend.payment.dto;

import com.setabite.backend.payment.enums.*;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PaymentDtos {
    private PaymentDtos() {}

    // ---------- checkout (shopkeeper) ----------

    /** Frontend ko Razorpay Checkout kholne ke liye jo chahiye. key_secret kabhi nahi jaata. */
    public record CheckoutView(String keyId, String razorpayOrderId, long amountPaise, String currency,
                               String name, String description, int timeoutSeconds,
                               String prefillName, String prefillEmail, UUID orderId, UUID hireId) {}

    public record VerifyRequest(
            @NotBlank @Size(max = 64) String razorpayOrderId,
            @NotBlank @Size(max = 64) String razorpayPaymentId,
            @NotBlank @Size(max = 200) String razorpaySignature) {}

    public enum PayState { PAID, PROCESSING, PENDING, FAILED, CLOSED }

    /** Frontend isko poll karta hai: browser callback par bharosa nahi, asli status server se */
    public record PayStatusView(PayState state, String message, UUID orderId, UUID hireId, String targetStatus) {}

    // ---------- shopkeeper payment history ----------
    public record MyRefundView(BigDecimal amount, RefundStatus status, Instant createdAt) {}

    public record PaymentView(UUID id, PaymentPurpose purpose, UUID orderId, UUID hireId,
                              String razorpayPaymentId, BigDecimal amount, String currency, String method,
                              PaymentStatus status, BigDecimal amountRefunded, Instant createdAt,
                              List<MyRefundView> refunds) {}

    // ---------- admin ----------
    public record RefundView(UUID id, UUID paymentId, String razorpayRefundId, BigDecimal amount,
                             RefundReason reason, RefundStatus status, String note, String lastError,
                             int attempts, Instant createdAt, Instant updatedAt) {}

    public record AdminPaymentView(UUID id, PaymentPurpose purpose, UUID orderId, UUID hireId,
                                   String razorpayPaymentId, String razorpayOrderId, BigDecimal amount,
                                   String currency, String method, PaymentStatus status,
                                   BigDecimal amountRefunded, Disposition disposition,
                                   String errorCode, String errorDescription, String disputeStatus,
                                   boolean capturePending, String lastError,
                                   String shopName, String ownerEmail,
                                   Instant capturedAt, Instant createdAt, List<RefundView> refunds) {}

    public record RefundRequest(
            @DecimalMin("1.00") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotBlank @Size(max = 500) String note) {}

    public record WebhookEventView(UUID id, String eventId, String eventType, WebhookStatus status,
                                   int attempts, String lastError, Instant receivedAt, Instant processedAt) {}
}
