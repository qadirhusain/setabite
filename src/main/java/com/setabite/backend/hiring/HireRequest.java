package com.setabite.backend.hiring;

import com.setabite.backend.user.InfluencerProfile;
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