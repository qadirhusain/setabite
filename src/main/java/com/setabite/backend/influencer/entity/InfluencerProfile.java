package com.setabite.backend.influencer.entity;

import com.setabite.backend.user.entity.User;
import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "influencer_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class InfluencerProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", unique = true)
    private User user;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(length = 1000)
    private String bio;

    @Column(name = "instagram_url")
    private String instagramUrl;

    @Column(name = "youtube_url")
    private String youtubeUrl;

    @Column(name = "followers_count")
    private Integer followersCount;

    @Column(name = "fee_per_video", precision = 10, scale = 2)
    private BigDecimal feePerVideo;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false)
    private VerificationStatus verificationStatus = VerificationStatus.PENDING;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    /**
     * Profile photo (private storage key); null = photo nahi lagayi
     */
    @Column(name = "photo_key", length = 100)
    private String photoKey;

    @Column(name = "photo_content_type", length = 50)
    private String photoContentType;

    @Column(name = "photo_updated_at")
    private Instant photoUpdatedAt;

    /**
     * Homepage ranking score (0-100), job se set hota hai
     */
    @Column(name = "rank_score", nullable = false)
    private double rankScore = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    @CreationTimestamp
    private Instant createdAt = Instant.now();
}
