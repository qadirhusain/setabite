package com.setabite.backend.auth.service;

import com.setabite.backend.auth.dto.AuthDtos.*;
import com.setabite.backend.auth.entity.EmailOtp;
import com.setabite.backend.auth.entity.PasswordResetToken;
import com.setabite.backend.auth.repository.EmailOtpRepository;
import com.setabite.backend.auth.repository.PasswordResetTokenRepository;
import com.setabite.backend.common.email.EmailService;
import com.setabite.backend.common.email.NotificationService;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.util.CityUtil;
import com.setabite.backend.common.util.PasswordPolicy;
import com.setabite.backend.influencer.entity.InfluencerProfile;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.ratelimit.model.RateLimitRule;
import com.setabite.backend.ratelimit.service.RateLimitService;
import com.setabite.backend.security.service.JwtService;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.entity.User;
import com.setabite.backend.user.enums.Role;
import com.setabite.backend.user.enums.VerificationStatus;
import com.setabite.backend.user.repository.UserRepository;
import com.setabite.backend.user.service.UserStatusService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_OTP_ATTEMPTS = 5;
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    private static final String SIGNUP_MSG =
            "Agar details sahi hain to email par 6-digit verification code bhej diya gaya hai";
    private static final String BAD_OTP = "OTP galat ya expire ho chuka hai";

    private final UserRepository userRepo;
    private final InfluencerProfileRepository influencerRepo;
    private final ShopkeeperProfileRepository shopkeeperRepo;
    private final PasswordResetTokenRepository tokenRepo;
    private final EmailOtpRepository otpRepo;
    private final PasswordEncoder encoder;
    private final JwtService jwtService;
    private final EmailService emailService;
    private final NotificationService notifier;
    private final UserStatusService userStatus;
    private final RateLimitService rateLimitService;
    private final String frontendUrl;
    private final long resetTokenMinutes;
    private final long otpMinutes;
    private final boolean devReturnOtp;
    private final String otpPepper;
    private final String dummyHash;

    public AuthService(UserRepository userRepo,
                       InfluencerProfileRepository influencerRepo,
                       ShopkeeperProfileRepository shopkeeperRepo,
                       PasswordResetTokenRepository tokenRepo,
                       EmailOtpRepository otpRepo,
                       PasswordEncoder encoder,
                       JwtService jwtService,
                       EmailService emailService,
                       NotificationService notifier,
                       UserStatusService userStatus,
                       RateLimitService rateLimitService,
                       @Value("${app.frontend-url}") String frontendUrl,
                       @Value("${app.reset-token-minutes}") long resetTokenMinutes,
                       @Value("${app.auth.otp-minutes:10}") long otpMinutes,
                       @Value("${app.auth.dev-return-otp:false}") boolean devReturnOtp,
                       @Value("${app.jwt.secret}") String jwtSecret) {
        this.userRepo = userRepo;
        this.influencerRepo = influencerRepo;
        this.shopkeeperRepo = shopkeeperRepo;
        this.tokenRepo = tokenRepo;
        this.otpRepo = otpRepo;
        this.encoder = encoder;
        this.jwtService = jwtService;
        this.emailService = emailService;
        this.notifier = notifier;
        this.userStatus = userStatus;
        this.rateLimitService = rateLimitService;
        this.frontendUrl = frontendUrl;
        this.resetTokenMinutes = resetTokenMinutes;
        this.otpMinutes = otpMinutes;
        this.devReturnOtp = devReturnOtp;
        this.otpPepper = jwtSecret;
        // Email na milne par bhi BCrypt ka same time lage (user enumeration timing se na pakda jaye)
        this.dummyHash = encoder.encode("timing-equalizer-" + RANDOM.nextLong());
    }

    // ---------- SIGNUP (account tab tak locked jab tak email OTP verify na ho) ----------

    @Transactional
    public SignupResponse signupShopkeeper(ShopkeeperSignupRequest req) {
        return register(req.name(), req.email(), req.password(), Role.SHOPKEEPER, user -> {
            ShopkeeperProfile profile = new ShopkeeperProfile();
            profile.setUser(user);
            profile.setShopName(req.shopName().trim());
            profile.setCity(CityUtil.normalize(req.city()));
            shopkeeperRepo.save(profile);
        });
    }

    @Transactional
    public SignupResponse signupInfluencer(InfluencerSignupRequest req) {
        return register(req.name(), req.email(), req.password(), Role.INFLUENCER, user -> {
            InfluencerProfile profile = new InfluencerProfile();
            profile.setUser(user);
            profile.setCity(CityUtil.normalize(req.city()));
            profile.setBio(blankToNull(req.bio()));
            profile.setInstagramUrl(blankToNull(req.instagramUrl()));
            profile.setYoutubeUrl(blankToNull(req.youtubeUrl()));
            profile.setFollowersCount(req.followersCount());
            profile.setFeePerVideo(req.feePerVideo());
            profile.setVerificationStatus(VerificationStatus.PENDING);
            influencerRepo.save(profile);
        });
    }

    private SignupResponse register(String name, String email, String rawPassword, Role role,
                                    Consumer<User> profileCreator) {
        String normalized = normalize(email);
        PasswordPolicy.assertAcceptable(rawPassword, normalized);
        rateLimitService.check(RateLimitRule.OTP_EMAIL, normalized);

        String hash = encoder.encode(rawPassword);   // hamesha, taaki response time se email ka pata na chale

        Optional<User> existing = userRepo.findByEmail(normalized);
        if (existing.isPresent()) {
            User old = existing.get();
            if (old.isEmailVerified() || old.getRole() == Role.ADMIN) {
                // Asli maalik ko khabar, signup karne wale ko wahi generic jawab
                notifier.afterCommit(() -> emailService.sendSignupAttemptNotice(old.getEmail(), old.getName()));
                return new SignupResponse(SIGNUP_MSG, normalized, null);
            }
            // Unverified purana account (pre-hijack rokne ke liye): naye signup se replace
            userRepo.delete(old);
            userRepo.flush();
        }

        User user = new User();
        user.setName(name.trim());
        user.setEmail(normalized);
        user.setPasswordHash(hash);
        user.setRole(role);
        user.setEmailVerified(false);
        userRepo.save(user);
        profileCreator.accept(user);

        String otp = issueOtp(user);
        return new SignupResponse(SIGNUP_MSG, normalized, devReturnOtp ? otp : null);
    }

    // ---------- VERIFY EMAIL ----------

    /** noRollbackFor: galat OTP par attempts counter commit hona chahiye, warna brute-force ho sakta hai */
    @Transactional(noRollbackFor = ApiException.class)
    public AuthResponse verifyEmail(VerifyEmailRequest req) {
        User user = userRepo.findByEmail(normalize(req.email())).orElseThrow(this::badOtp);
        if (user.isEmailVerified()) throw badOtp();

        List<EmailOtp> active = otpRepo.findActiveForUser(user.getId());
        if (active.isEmpty()) throw badOtp();
        EmailOtp otp = active.get(0);

        if (otp.getExpiresAt().isBefore(Instant.now()) || otp.getAttempts() >= MAX_OTP_ATTEMPTS) {
            otp.setUsed(true);
            throw badOtp();
        }
        if (!constantTimeEquals(otp.getCodeHash(), hashOtp(user, req.otp()))) {
            otp.setAttempts(otp.getAttempts() + 1);
            if (otp.getAttempts() >= MAX_OTP_ATTEMPTS) otp.setUsed(true);
            throw badOtp();
        }

        otp.setUsed(true);
        user.setEmailVerified(true);
        userRepo.save(user);
        otpRepo.invalidateAllForUser(user.getId());

        notifier.afterCommit(() -> emailService.sendWelcome(user.getEmail(), user.getName(), user.getRole().name()));
        return toResponse(user, verificationStatusOf(user));
    }

    // ---------- RESEND OTP (hamesha same generic jawab) ----------

    @Transactional
    public MessageResponse resendOtp(ResendOtpRequest req) {
        String email = normalize(req.email());
        rateLimitService.check(RateLimitRule.OTP_EMAIL, email);

        userRepo.findByEmail(email).filter(u -> !u.isEmailVerified()).ifPresent(user -> {
            Optional<Instant> last = otpRepo.latestCreatedAt(user.getId());
            if (last.isPresent() && last.get().plus(RESEND_COOLDOWN).isAfter(Instant.now())) {
                return;   // cooldown: silently skip, response same rehta hai
            }
            issueOtp(user);
        });
        return new MessageResponse("Agar ye email verify hone baaki hai to naya code bhej diya gaya hai");
    }

    // ---------- LOGIN (teeno roles ke liye same endpoint) ----------

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest req) {
        User user = userRepo.findByEmail(normalize(req.email())).orElse(null);

        // User na mile to bhi BCrypt chalao: timing same
        String hash = (user == null || user.getPasswordHash() == null) ? dummyHash : user.getPasswordHash();
        boolean passwordOk = encoder.matches(req.password(), hash);

        if (user == null || user.getPasswordHash() == null || !passwordOk || !user.isEnabled()) {
            throw invalidCredentials();
        }
        if (!user.isEmailVerified()) {
            // Password sahi tha, to ab ye batana safe hai
            throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED");
        }
        return toResponse(user, verificationStatusOf(user));
    }

    // ---------- FORGOT PASSWORD ----------

    @Transactional
    public MessageResponse forgotPassword(ForgotPasswordRequest req) {
        String email = normalize(req.email());
        userRepo.findByEmail(email).ifPresent(user -> {
            tokenRepo.invalidateAllForUser(user.getId());

            String rawToken = generateRawToken();
            PasswordResetToken prt = new PasswordResetToken();
            prt.setUser(user);
            prt.setTokenHash(sha256(rawToken));
            prt.setExpiresAt(Instant.now().plus(resetTokenMinutes, ChronoUnit.MINUTES));
            tokenRepo.save(prt);

            String link = frontendUrl + "/reset-password?token=" + rawToken;
            notifier.afterCommit(() -> emailService.sendPasswordReset(user.getEmail(), link, resetTokenMinutes));
        });
        return new MessageResponse("Agar ye email registered hai to reset link bhej diya gaya hai");
    }

    // ---------- RESET PASSWORD ----------

    @Transactional
    public MessageResponse resetPassword(ResetPasswordRequest req) {
        PasswordResetToken prt = tokenRepo.findByTokenHash(sha256(req.token()))
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Token invalid ya expire ho chuka hai"));

        if (prt.isUsed() || prt.getExpiresAt().isBefore(Instant.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Token invalid ya expire ho chuka hai");
        }

        User user = prt.getUser();
        PasswordPolicy.assertAcceptable(req.newPassword(), user.getEmail());

        // naya password purane jaisa nahi hona chahiye
        if (user.getPasswordHash() != null
                && encoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Naya password purane password se alag hona chahiye");
        }

        user.setPasswordHash(encoder.encode(req.newPassword()));
        user.setPasswordChangedAt(Instant.now());      // purane saare JWT invalid
        user.setEmailVerified(true);                   // reset link email par aaya tha, yani email ka maalik hai
        prt.setUsed(true);
        tokenRepo.invalidateAllForUser(user.getId());
        otpRepo.invalidateAllForUser(user.getId());
        userRepo.save(user);

        userStatus.evictAfterCommit(user.getId());
        notifier.afterCommit(() -> emailService.sendPasswordChanged(user.getEmail(), user.getName()));
        return new MessageResponse("Password successfully change ho gaya hai");
    }

    // ---------- helpers ----------

    /** Naya OTP: purane sab invalid, naya hash karke save, email afterCommit. Raw OTP return (sirf dev flag ke liye). */
    private String issueOtp(User user) {
        otpRepo.invalidateAllForUser(user.getId());
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));

        EmailOtp otp = new EmailOtp();
        otp.setUser(user);
        otp.setCodeHash(hashOtp(user, code));
        otp.setExpiresAt(Instant.now().plus(otpMinutes, ChronoUnit.MINUTES));
        otpRepo.save(otp);

        notifier.afterCommit(() -> emailService.sendOtp(user.getEmail(), user.getName(), code, otpMinutes));
        return code;
    }

    private String hashOtp(User user, String code) {
        return sha256(user.getId() + ":" + code + ":" + otpPepper);
    }

    private VerificationStatus verificationStatusOf(User user) {
        if (user.getRole() != Role.INFLUENCER) return null;
        return influencerRepo.findByUserId(user.getId())
                .map(InfluencerProfile::getVerificationStatus)
                .orElse(VerificationStatus.PENDING);
    }

    private AuthResponse toResponse(User u, VerificationStatus vs) {
        return new AuthResponse(jwtService.generateToken(u), "Bearer",
                u.getId(), u.getName(), u.getEmail(), u.getRole().name(),
                vs == null ? null : vs.name());
    }

    private ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "Email ya password galat hai");
    }

    private ApiException badOtp() {
        return new ApiException(HttpStatus.BAD_REQUEST, BAD_OTP);
    }

    private String normalize(String email) {
        return email.trim().toLowerCase();
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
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
