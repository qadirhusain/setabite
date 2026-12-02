package com.setabite.backend.hiring.entity;

import com.setabite.backend.hiring.enums.ExtraFeeStatus;
import com.setabite.backend.hiring.enums.HireStatus;
import com.setabite.backend.influencer.entity.InfluencerProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "hire_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class HireRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private PlanOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "influencer_profile_id")
    private InfluencerProfile influencer;

    @Column(name = "video_count", nullable = false)
    private int videoCount;

    @Column(name = "same_city", nullable = false)
    private boolean sameCity;

    @Column(name = "fee_per_video", precision = 10, scale = 2)
    private BigDecimal feePerVideo;

    @Column(name = "extra_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal extraFee = BigDecimal.ZERO;

    /** extra_fee ka paise mein snapshot */
    @Column(name = "extra_fee_paise", nullable = false)
    private long extraFeePaise;

    /** Extra fee tab payable hoti hai jab influencer request accept kare */
    @Enumerated(EnumType.STRING)
    @Column(name = "extra_fee_status", nullable = false, length = 10)
    private ExtraFeeStatus extraFeeStatus = ExtraFeeStatus.NONE;

    @Column(name = "razorpay_order_id", length = 64)
    private String razorpayOrderId;

    @Column(name = "extra_fee_payment_id")
    private UUID extraFeePaymentId;

    @Column(name = "extra_fee_paid_at")
    private Instant extraFeePaidAt;

    @Column(name = "last_reconciled_at")
    private Instant lastReconciledAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HireStatus status = HireStatus.REQUESTED;

    @Column(name = "decision_reason", length = 500)
    private String decisionReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "decided_at")
    private Instant decidedAt;
}