package com.setabite.backend.hiring.entity;

import com.setabite.backend.hiring.enums.OrderStatus;
import com.setabite.backend.payment.enums.PaymentMethod;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "plan_orders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PlanOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_profile_id")
    private ShopkeeperProfile shop;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id")
    private Plan plan;

    @Column(name = "plan_name", nullable = false, length = 100)
    private String planName;

    @Column(name = "plan_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal planPrice;

    @Column(name = "influencer_videos", nullable = false)
    private int influencerVideos;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status = OrderStatus.PENDING_PAYMENT;

    /** plan_price ka paise mein snapshot: Razorpay ko yahi amount jata hai */
    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "razorpay_order_id", length = 64)
    private String razorpayOrderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 10)
    private PaymentMethod paymentMethod;

    @Column(name = "expires_at")
    private Instant expiresAt;

    /** Jis payment se ye order activate hua */
    @Column(name = "paid_payment_id")
    private UUID paidPaymentId;

    @Column(name = "last_reconciled_at")
    private Instant lastReconciledAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "confirmed_by")
    private UUID confirmedBy;

    /** Admin manual confirm ka audit: bank/UPI reference, amount, note */
    @Column(name = "manual_reference", length = 100)
    private String manualReference;

    @Column(name = "manual_note", length = 500)
    private String manualNote;

    @Column(name = "manual_amount_paise")
    private Long manualAmountPaise;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
}