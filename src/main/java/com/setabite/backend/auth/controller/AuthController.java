package com.setabite.backend.auth.controller;

import com.setabite.backend.auth.dto.AuthDtos;
import com.setabite.backend.auth.service.AuthService;
import com.setabite.backend.auth.service.GoogleAuthService;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.exception.TooManyRequestsException;
import com.setabite.backend.ratelimit.model.RateLimitRule;
import com.setabite.backend.ratelimit.model.RateLimitResult;
import com.setabite.backend.ratelimit.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final GoogleAuthService googleAuthService;
    private final RateLimitService rateLimitService;

    public AuthController(AuthService authService,
                          GoogleAuthService googleAuthService,
                          RateLimitService rateLimitService) {
        this.authService = authService;
        this.googleAuthService = googleAuthService;
        this.rateLimitService = rateLimitService;
    }

    // 202: account ban gaya ya nahi, ye response se pata nahi chalta (email enumeration band)
    @PostMapping("/signup/shopkeeper")
    public ResponseEntity<AuthDtos.SignupResponse> signupShopkeeper(@Valid @RequestBody AuthDtos.ShopkeeperSignupRequest req) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(authService.signupShopkeeper(req));
    }

    @PostMapping("/signup/influencer")
    public ResponseEntity<AuthDtos.SignupResponse> signupInfluencer(@Valid @RequestBody AuthDtos.InfluencerSignupRequest req) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(authService.signupInfluencer(req));
    }

    @PostMapping("/verify-email")
    public AuthDtos.AuthResponse verifyEmail(@Valid @RequestBody AuthDtos.VerifyEmailRequest req) {
        return authService.verifyEmail(req);
    }

    @PostMapping("/resend-otp")
    public AuthDtos.MessageResponse resendOtp(@Valid @RequestBody AuthDtos.ResendOtpRequest req) {
        return authService.resendOtp(req);
    }

    @PostMapping("/login")
    public AuthDtos.AuthResponse login(@Valid @RequestBody AuthDtos.LoginRequest req, HttpServletRequest http) {
        String email = req.email().trim().toLowerCase();

        // Har attempt par (email+IP) limit, aur sirf galat password par email-wide limit (IP badalne se nahi tootti)
        rateLimitService.check(RateLimitRule.LOGIN_EMAIL, email + "|" + http.getRemoteAddr());
        if (rateLimitService.isExhausted(RateLimitRule.LOGIN_FAIL_EMAIL, email)) {
            throw new TooManyRequestsException(900);
        }
        try {
            return authService.login(req);
        } catch (ApiException e) {
            if (e.getStatus() == HttpStatus.UNAUTHORIZED) {
                RateLimitResult r = rateLimitService.tryConsume(RateLimitRule.LOGIN_FAIL_EMAIL, email);
                if (!r.allowed()) throw new TooManyRequestsException(r.retryAfterSeconds());
            }
            throw e;
        }
    }

    @PostMapping("/google")
    public AuthDtos.AuthResponse google(@Valid @RequestBody AuthDtos.GoogleLoginRequest req, HttpServletRequest http) {
        return googleAuthService.authenticate(req, http.getRemoteAddr());
    }

    @PostMapping("/forgot-password")
    public AuthDtos.MessageResponse forgotPassword(@Valid @RequestBody AuthDtos.ForgotPasswordRequest req) {
        String email = req.email().trim().toLowerCase();
        rateLimitService.check(RateLimitRule.FORGOT_EMAIL, email);
        return authService.forgotPassword(req);
    }

    @PostMapping("/reset-password")
    public AuthDtos.MessageResponse resetPassword(@Valid @RequestBody AuthDtos.ResetPasswordRequest req) {
        return authService.resetPassword(req);
    }
}
