package com.setabite.backend.user.dto;

import com.setabite.backend.user.enums.VerificationStatus;
import com.setabite.backend.common.util.UrlRules;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class ProfileDtos {
    private ProfileDtos() {}


    public record InfluencerProfileView(
            UUID profileId, String name, String email, String city, String bio,
            String instagramUrl, String youtubeUrl, Integer followersCount,
            BigDecimal feePerVideo, VerificationStatus status,
            String rejectionReason, Instant verifiedAt, boolean hasPhoto, String photoUrl) {}

    public record UpdateInfluencerRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 100) String city,
            @Size(max = 1000) String bio,
            @Size(max = 255) @Pattern(regexp = UrlRules.INSTAGRAM, message = UrlRules.INSTAGRAM_MSG) String instagramUrl,
            @Size(max = 255) @Pattern(regexp = UrlRules.YOUTUBE, message = UrlRules.YOUTUBE_MSG) String youtubeUrl,
            @PositiveOrZero @Max(1_000_000_000) Integer followersCount,
            @DecimalMin("0.0") @Digits(integer = 8, fraction = 2) BigDecimal feePerVideo) {}

    public record ShopkeeperProfileView(
            UUID shopId, String ownerName, String email, String shopName, String city,
            String address, String mapsUrl, VerificationStatus status,
            boolean submitted, String rejectionReason) {}

    public record UpdateShopkeeperRequest(
            @NotBlank @Size(max = 100) String ownerName,
            @NotBlank @Size(max = 150) String shopName,
            @NotBlank @Size(max = 100) String city,
            @Size(max = 500) String address,
            @Size(max = 500) @Pattern(regexp = UrlRules.LINK, message = UrlRules.LINK_MSG)
            String mapsUrl) {}
}