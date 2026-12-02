package com.setabite.backend.auth.controller;

import com.setabite.backend.ratelimit.model.RateLimitRule;
import com.setabite.backend.ratelimit.service.RateLimitService;
import com.setabite.backend.auth.dto.AuthDtos;
import com.setabite.backend.auth.service.AuthService;
import com.setabite.backend.auth.service.GoogleAuthService;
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

    @PostMapping("/signup/shopkeeper")
    public ResponseEntity<AuthDtos.AuthResponse> signupShopkeeper(@Valid @RequestBody AuthDtos.ShopkeeperSignupRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signupShopkeeper(req));
    }

    @PostMapping("/signup/influencer")
    public ResponseEntity<AuthDtos.AuthResponse> signupInfluencer(@Valid @RequestBody AuthDtos.InfluencerSignupRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signupInfluencer(req));
    }

    @PostMapping("/login")
    public AuthDtos.AuthResponse login(@Valid @RequestBody AuthDtos.LoginRequest req, HttpServletRequest http) {
        rateLimitService.check(RateLimitRule.LOGIN_EMAIL,
                req.email().trim().toLowerCase() + "|" + http.getRemoteAddr());
        return authService.login(req);
    }

    @PostMapping("/google")
    public AuthDtos.AuthResponse google(@Valid @RequestBody AuthDtos.GoogleLoginRequest req, HttpServletRequest http) {
        return googleAuthService.authenticate(req, http.getRemoteAddr());
    }

    @PostMapping("/forgot-password")
    public AuthDtos.MessageResponse forgotPassword(@Valid @RequestBody AuthDtos.ForgotPasswordRequest req) {
        rateLimitService.check(RateLimitRule.FORGOT_EMAIL, req.email().trim().toLowerCase());
        return authService.forgotPassword(req);
    }

    @PostMapping("/reset-password")
    public AuthDtos.MessageResponse resetPassword(@Valid @RequestBody AuthDtos.ResetPasswordRequest req) {
        return authService.resetPassword(req);
    }
}