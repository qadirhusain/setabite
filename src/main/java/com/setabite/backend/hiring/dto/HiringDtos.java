package com.setabite.backend.hiring.dto;

import com.setabite.backend.hiring.enums.ExtraFeeStatus;
import com.setabite.backend.hiring.enums.HireStatus;
import com.setabite.backend.hiring.enums.OrderStatus;
import com.setabite.backend.payment.enums.PaymentMethod;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class HiringDtos {
    private HiringDtos() {}

    public record PlanView(UUID id, String name, String description, BigDecimal price,
                           int influencerVideos, boolean active) {}

    public record PlanRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 1000) String description,
            @NotNull @DecimalMin("0.0") @Digits(integer = 8, fraction = 2) BigDecimal price,
            @NotNull @Min(0) Integer influencerVideos,
            Boolean active) {}

    /** Manual confirm: bank/UPI reference aur amount likhna zaroori (audit + galti se confirm rokne ke liye) */
    public record ConfirmPaymentRequest(
            @NotBlank @Size(max = 100) String reference,
            @NotNull @Positive Long amountPaise,
            @Size(max = 500) String note) {}

    public record CreateOrderRequest(@NotNull UUID planId) {}

    public record OrderView(UUID id, UUID planId, String planName, BigDecimal planPrice,
                            int influencerVideos, long videosUsed, OrderStatus status,
                            Instant paidAt, Instant createdAt,
                            PaymentMethod paymentMethod, Instant expiresAt) {}

    public record AdminOrderView(UUID id, String shopName, String city, String ownerName,
                                 String email, String planName, BigDecimal planPrice,
                                 int influencerVideos, long videosUsed, OrderStatus status,
                                 Instant paidAt, Instant createdAt,
                                 PaymentMethod paymentMethod, Instant expiresAt) {}

    public record CreateHireRequest(
            @NotNull UUID influencerProfileId,
            @NotNull @Min(1) @Max(10) Integer videoCount) {}

    public record RejectHireRequest(@NotBlank @Size(max = 500) String reason) {}

    // Shopkeeper ke liye
    public record HireView(UUID id, UUID orderId, UUID influencerProfileId, String influencerName,
                           String influencerCity, int videoCount, boolean sameCity,
                           BigDecimal extraFee, HireStatus status, String decisionReason,
                           Instant createdAt, Instant decidedAt, ExtraFeeStatus extraFeeStatus, String photoUrl) {}

    // Influencer ke liye
    public record InfluencerHireView(UUID id, UUID orderId, String shopName, String shopCity,
                                     int videoCount, boolean sameCity, BigDecimal extraFee,
                                     HireStatus status, String decisionReason,
                                     Instant createdAt, Instant decidedAt, ExtraFeeStatus extraFeeStatus) {}

    public record AdminHireView(UUID id, UUID orderId, String shopName, String shopCity,
                                UUID influencerProfileId, String influencerName, String influencerCity,
                                int videoCount, boolean sameCity, BigDecimal extraFee,
                                HireStatus status, String decisionReason,
                                Instant createdAt, Instant decidedAt, ExtraFeeStatus extraFeeStatus, boolean hasPhoto) {}
}