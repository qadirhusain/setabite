package com.setabite.backend.auth.dto;

import com.setabite.backend.user.enums.Role;
import jakarta.validation.constraints.*;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    private static final String PWD_REGEX = "^(?=.*[A-Za-z])(?=.*\\d).+$";
    private static final String PWD_MSG = "Password mein letter aur number dono hone chahiye";

    public record ShopkeeperSignupRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72) @Pattern(regexp = PWD_REGEX, message = PWD_MSG) String password,
            @NotBlank @Size(max = 150) String shopName,
            @NotBlank @Size(max = 100) String city) {}

    public record InfluencerSignupRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72) @Pattern(regexp = PWD_REGEX, message = PWD_MSG) String password,
            @NotBlank @Size(max = 100) String city,
            @Size(max = 1000) String bio,
            @Size(max = 255) String instagramUrl,
            @Size(max = 255) String youtubeUrl,
            @PositiveOrZero Integer followersCount,
            @DecimalMin("0.0") java.math.BigDecimal feePerVideo) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password) {}

    public record ForgotPasswordRequest(@NotBlank @Email String email) {}

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 8, max = 72) @Pattern(regexp = PWD_REGEX, message = PWD_MSG) String newPassword) {}

    public record GoogleLoginRequest(
            @NotBlank String idToken,
            Role role,                       // sirf naye user ke liye (SHOPKEEPER / INFLUENCER)
            @Size(max = 100) String city,
            @Size(max = 150) String shopName, // SHOPKEEPER ke liye zaroori
            @Size(max = 1000) String bio,
            @Size(max = 255) String instagramUrl,
            @Size(max = 255) String youtubeUrl,
            @PositiveOrZero Integer followersCount,
            @DecimalMin("0.0") java.math.BigDecimal feePerVideo) {}

    public record AuthResponse(
            String accessToken,
            String tokenType,
            UUID userId,
            String name,
            String email,
            String role,
            String verificationStatus) {}   // sirf INFLUENCER ke liye, baaki ke liye null

    public record MessageResponse(String message) {}
}