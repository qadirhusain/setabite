package com.setabite.backend.auth.service;

import com.setabite.backend.auth.entity.PasswordResetToken;
import com.setabite.backend.auth.repository.PasswordResetTokenRepository;
import com.setabite.backend.common.email.EmailService;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.influencer.entity.InfluencerProfile;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.security.service.JwtService;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.entity.User;
import com.setabite.backend.user.enums.Role;
import com.setabite.backend.user.enums.VerificationStatus;
import com.setabite.backend.user.repository.UserRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import com.setabite.backend.auth.dto.AuthDtos.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepo;
    private final InfluencerProfileRepository influencerRepo;
    private final ShopkeeperProfileRepository shopkeeperRepo;
    private final PasswordResetTokenRepository tokenRepo;
    private final PasswordEncoder encoder;
    private final JwtService jwtService;
    private final EmailService emailService;
    private final String frontendUrl;
    private final long resetTokenMinutes;

    public AuthService(UserRepository userRepo,
                       InfluencerProfileRepository influencerRepo,
                       ShopkeeperProfileRepository shopkeeperRepo,
                       PasswordResetTokenRepository tokenRepo,
                       PasswordEncoder encoder,
                       JwtService jwtService,
                       EmailService emailService,
                       @Value("${app.frontend-url}") String frontendUrl,
                       @Value("${app.reset-token-minutes}") long resetTokenMinutes) {
        this.userRepo = userRepo;
        this.influencerRepo = influencerRepo;
        this.shopkeeperRepo = shopkeeperRepo;
        this.tokenRepo = tokenRepo;
        this.encoder = encoder;
        this.jwtService = jwtService;
        this.emailService = emailService;
        this.frontendUrl = frontendUrl;
        this.resetTokenMinutes = resetTokenMinutes;
    }

    // ---------- SHOPKEEPER SIGNUP ----------
    @Transactional
    public AuthResponse signupShopkeeper(ShopkeeperSignupRequest req) {
        User user = createUser(req.name(), req.email(), req.password(), Role.SHOPKEEPER);

        ShopkeeperProfile profile = new ShopkeeperProfile();
        profile.setUser(user);
        profile.setShopName(req.shopName().trim());
        profile.setCity(req.city().trim());
        shopkeeperRepo.save(profile);

        return toResponse(user, null);
    }

    // ---------- INFLUENCER SIGNUP (verification PENDING) ----------
    @Transactional
    public AuthResponse signupInfluencer(InfluencerSignupRequest req) {
        User user = createUser(req.name(), req.email(), req.password(), Role.INFLUENCER);

        InfluencerProfile profile = new InfluencerProfile();
        profile.setUser(user);
        profile.setCity(req.city().trim());
        profile.setBio(req.bio());
        profile.setInstagramUrl(req.instagramUrl());
        profile.setYoutubeUrl(req.youtubeUrl());
        profile.setFollowersCount(req.followersCount());
        profile.setFeePerVideo(req.feePerVideo());
        profile.setVerificationStatus(VerificationStatus.PENDING);
        influencerRepo.save(profile);

        return toResponse(user, VerificationStatus.PENDING);
    }

    // ---------- LOGIN (teeno roles ke liye same endpoint) ----------
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest req) {
        User user = userRepo.findByEmail(normalize(req.email()))
                .orElseThrow(this::invalidCredentials);

        if (!user.isEnabled()
                || user.getPasswordHash() == null
                || !encoder.matches(req.password(), user.getPasswordHash())) {
            throw invalidCredentials();
        }

        VerificationStatus vs = null;
        if (user.getRole() == Role.INFLUENCER) {
            vs = influencerRepo.findByUserId(user.getId())
                    .map(InfluencerProfile::getVerificationStatus)
                    .orElse(VerificationStatus.PENDING);
        }
        return toResponse(user, vs);
    }

    // ---------- FORGOT PASSWORD (same as before) ----------
    @Transactional
    public MessageResponse forgotPassword(ForgotPasswordRequest req) {
        userRepo.findByEmail(normalize(req.email())).ifPresent(user -> {
            tokenRepo.invalidateAllForUser(user.getId());

            String rawToken = generateRawToken();
            PasswordResetToken prt = new PasswordResetToken();
            prt.setUser(user);
            prt.setTokenHash(sha256(rawToken));
            prt.setExpiresAt(Instant.now().plus(resetTokenMinutes, ChronoUnit.MINUTES));
            tokenRepo.save(prt);

            String link = frontendUrl + "/reset-password?token=" + rawToken;
            emailService.sendPasswordReset(user.getEmail(), link, resetTokenMinutes);
        });
        return new MessageResponse("Agar ye email registered hai to reset link bhej diya gaya hai");
    }

    // ---------- RESET PASSWORD (same as before) ----------
    @Transactional
    public MessageResponse resetPassword(ResetPasswordRequest req) {
        PasswordResetToken prt = tokenRepo.findByTokenHash(sha256(req.token()))
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Token invalid ya expire ho chuka hai"));

        if (prt.isUsed() || prt.getExpiresAt().isBefore(Instant.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Token invalid ya expire ho chuka hai");
        }

        User user = prt.getUser();
        user.setPasswordHash(encoder.encode(req.newPassword()));
        prt.setUsed(true);
        userRepo.save(user);

        return new MessageResponse("Password successfully change ho gaya hai");
    }

    // ---------- helpers ----------
    private User createUser(String name, String email, String rawPassword, Role role) {
        String normalized = normalize(email);
        if (userRepo.existsByEmail(normalized)) {
            throw new ApiException(HttpStatus.CONFLICT, "Is email se account pehle se bana hua hai");
        }
        User user = new User();
        user.setName(name.trim());
        user.setEmail(normalized);
        user.setPasswordHash(encoder.encode(rawPassword));
        user.setRole(role);
        return userRepo.save(user);
    }

    private AuthResponse toResponse(User u, VerificationStatus vs) {
        return new AuthResponse(jwtService.generateToken(u), "Bearer",
                u.getId(), u.getName(), u.getEmail(), u.getRole().name(),
                vs == null ? null : vs.name());
    }

    private ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "Email ya password galat hai");
    }

    private String normalize(String email) {
        return email.trim().toLowerCase();
    }

    private String generateRawToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
