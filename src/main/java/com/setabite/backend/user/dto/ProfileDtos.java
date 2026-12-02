package com.setabite.backend.user.dto;

import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class ProfileDtos {
    private ProfileDtos() {}

    private static final String URL_REGEX = "^$|^https?://.+";
    private static final String URL_MSG = "Link http(s):// se shuru hona chahiye";

    public record InfluencerProfileView(
            UUID profileId, String name, String email, String city, String bio,
            String instagramUrl, String youtubeUrl, Integer followersCount,
            BigDecimal feePerVideo, VerificationStatus status,
            String rejectionReason, Instant verifiedAt) {}

    public record UpdateInfluencerRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 100) String city,
            @Size(max = 1000) String bio,
            @Size(max = 255) @Pattern(regexp = URL_REGEX, message = URL_MSG) String instagramUrl,
            @Size(max = 255) @Pattern(regexp = URL_REGEX, message = URL_MSG) String youtubeUrl,
            @PositiveOrZero Integer followersCount,
            @DecimalMin("0.0") BigDecimal feePerVideo) {}

    public record ShopkeeperProfileView(
            UUID shopId, String ownerName, String email, String shopName, String city,
            String address, String mapsUrl, VerificationStatus status,
            boolean submitted, String rejectionReason) {}

    public record UpdateShopkeeperRequest(
            @NotBlank @Size(max = 100) String ownerName,
            @NotBlank @Size(max = 150) String shopName,
            @NotBlank @Size(max = 100) String city,
            @Size(max = 500) String address,
            @Size(max = 500) @Pattern(regexp = URL_REGEX, message = "Maps link http(s) se shuru hona chahiye")
            String mapsUrl) {}
}