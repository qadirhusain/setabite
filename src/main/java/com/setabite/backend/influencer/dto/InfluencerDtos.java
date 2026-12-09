package com.setabite.backend.influencer.dto;

import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class InfluencerDtos {
    private InfluencerDtos() {}

    // Admin ke liye (poori detail)
    public record AdminInfluencerView(
            UUID profileId, UUID userId, String name, String email, String city,
            String bio, String instagramUrl, String youtubeUrl,
            Integer followersCount, BigDecimal feePerVideo,
            VerificationStatus status, String rejectionReason, Instant createdAt, boolean hasPhoto) {}

    // Public ke liye (email jaisi private cheez nahi)
    public record PublicInfluencerView(
            UUID profileId, String name, String city, String bio,
            String instagramUrl, String youtubeUrl,
            Integer followersCount, BigDecimal feePerVideo, String photoUrl) {}

    public record RejectRequest(@NotBlank @Size(max = 500) String reason) {}
}
