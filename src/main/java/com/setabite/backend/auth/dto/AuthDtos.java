package com.setabite.backend.auth.dto;

import com.setabite.backend.common.util.PasswordPolicy;
import com.setabite.backend.common.util.UrlRules;
import com.setabite.backend.user.enums.Role;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public record ShopkeeperSignupRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72)
            @Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE) String password,
            @NotBlank @Size(max = 150) String shopName,
            @NotBlank @Size(max = 100) String city) {}

    public record InfluencerSignupRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72)
            @Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE) String password,
            @NotBlank @Size(max = 100) String city,
            @Size(max = 1000) String bio,
            @Size(max = 255) @Pattern(regexp = UrlRules.INSTAGRAM, message = UrlRules.INSTAGRAM_MSG) String instagramUrl,
            @Size(max = 255) @Pattern(regexp = UrlRules.YOUTUBE, message = UrlRules.YOUTUBE_MSG) String youtubeUrl,
            @PositiveOrZero @Max(1_000_000_000) Integer followersCount,
            @DecimalMin("0.0") @Digits(integer = 8, fraction = 2) BigDecimal feePerVideo) {}

    public record LoginRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 128) String password) {}

    public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 255) String email) {}

    public record ResetPasswordRequest(
            @NotBlank @Size(max = 200) String token,
            @NotBlank @Size(min = 8, max = 72)
            @Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE) String newPassword) {}

    public record VerifyEmailRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Pattern(regexp = "^\\d{6}$", message = "OTP 6 digit ka hona chahiye") String otp) {}

    public record ResendOtpRequest(@NotBlank @Email @Size(max = 255) String email) {}

    public record GoogleLoginRequest(
            @NotBlank @Size(max = 4096) String idToken,
            Role role,                       // sirf naye user ke liye (SHOPKEEPER / INFLUENCER)
            @Size(max = 100) String city,
            @Size(max = 150) String shopName, // SHOPKEEPER ke liye zaroori
            @Size(max = 1000) String bio,
            @Size(max = 255) @Pattern(regexp = UrlRules.INSTAGRAM, message = UrlRules.INSTAGRAM_MSG) String instagramUrl,
            @Size(max = 255) @Pattern(regexp = UrlRules.YOUTUBE, message = UrlRules.YOUTUBE_MSG) String youtubeUrl,
            @PositiveOrZero @Max(1_000_000_000) Integer followersCount,
            @DecimalMin("0.0") @Digits(integer = 8, fraction = 2) BigDecimal feePerVideo) {}

    public record AuthResponse(
            String accessToken,
            String tokenType,
            UUID userId,
            String name,
            String email,
            String role,
            String verificationStatus) {}   // sirf INFLUENCER ke liye, baaki ke liye null

    /** Signup ke baad: token nahi milta, pehle email OTP verify karna hai. devOtp sirf dev flag ON hone par. */
    public record SignupResponse(String message, String email, String devOtp) {}

    public record MessageResponse(String message) {}
}
