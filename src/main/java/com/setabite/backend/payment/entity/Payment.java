package com.setabite.backend.payment.entity;

import com.setabite.backend.payment.enums.Disposition;
import com.setabite.backend.payment.util.Money;
import com.setabite.backend.payment.enums.PaymentPurpose;
import com.setabite.backend.payment.enums.PaymentStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** Razorpay ka ek payment attempt jo hamare kisi order/hire se juda hai */
@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentPurpose purpose;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "hire_id")
    private UUID hireId;

    @Column(name = "razorpay_payment_id", nullable = false, unique = true, length = 64)
    private String razorpayPaymentId;

    @Column(name = "razorpay_order_id", length = 64)
    private String razorpayOrderId;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(nullable = false, length = 3)
    private String currency = Money.CURRENCY;

    @Column(length = 30)
    private String method;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(name = "amount_refunded_paise", nullable = false)
    private long amountRefundedPaise;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Disposition disposition = Disposition.PENDING;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @Column(name = "error_description", length = 500)
    private String errorDescription;

    @Column(name = "capture_pending", nullable = false)
    private boolean capturePending;

    @Column(name = "action_attempts", nullable = false)
    private int actionAttempts;

    @Column(name = "next_action_at")
    private Instant nextActionAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "dispute_status", length = 40)
    private String disputeStatus;

    @Column(name = "captured_at")
    private Instant capturedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }
}
