package com.setabite.backend.auth.service;

import com.setabite.backend.auth.client.GoogleTokenVerifier.GoogleUser;
import com.setabite.backend.auth.client.GoogleTokenVerifier;
import com.setabite.backend.auth.dto.AuthDtos.*;
import com.setabite.backend.common.email.EmailService;
import com.setabite.backend.common.email.NotificationService;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.util.CityUtil;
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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoogleAuthService {

    private final GoogleTokenVerifier verifier;
    private final UserRepository userRepo;
    private final ShopkeeperProfileRepository shopkeeperRepo;
    private final InfluencerProfileRepository influencerRepo;
    private final JwtService jwtService;
    private final RateLimitService rateLimitService;
    private final EmailService emailService;
    private final NotificationService notifier;

    public GoogleAuthService(GoogleTokenVerifier verifier,
                             UserRepository userRepo,
                             ShopkeeperProfileRepository shopkeeperRepo,
                             InfluencerProfileRepository influencerRepo,
                             JwtService jwtService,
                             RateLimitService rateLimitService,
                             EmailService emailService,
                             NotificationService notifier) {
        this.verifier = verifier;
        this.userRepo = userRepo;
        this.shopkeeperRepo = shopkeeperRepo;
        this.influencerRepo = influencerRepo;
        this.jwtService = jwtService;
        this.rateLimitService = rateLimitService;
        this.emailService = emailService;
        this.notifier = notifier;
    }

    @Transactional
    public AuthResponse authenticate(GoogleLoginRequest req, String clientIp) {
        GoogleUser g = verifier.verify(req.idToken());

        if (!g.emailVerified()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Google account ka email verified nahi hai");
        }
        String email = g.email().trim().toLowerCase();

        // 1) Google account pehle se linked? 2) Same email ka password wala account?
        User user = userRepo.findByGoogleSub(g.sub())
                .or(() -> userRepo.findByEmail(email))
                .orElse(null);

        // Unverified password account (kisi ne is email se pehle signup kiya tha, OTP verify nahi hua):
        // Google ne email verify kar diya hai, to wo account hata kar asli maalik ka naya account banega.
        if (user != null && !user.isEmailVerified() && user.getGoogleSub() == null
                && user.getRole() != Role.ADMIN) {
            userRepo.delete(user);
            userRepo.flush();
            user = null;
        }

        if (user != null) {
            return loginExisting(user, g);
        }
        return signupNew(req, g, email, clientIp);
    }

    // ---------- existing user ----------
    private AuthResponse loginExisting(User user, GoogleUser g) {
        if (user.getRole() == Role.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin sirf email/password se login kar sakta hai");
        }
        if (!user.isEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ye account disable hai");
        }
        user.setEmailVerified(true);
        if (user.getGoogleSub() == null) {
            user.setGoogleSub(g.sub());                     // account link
        } else if (!user.getGoogleSub().equals(g.sub())) {
            throw new ApiException(HttpStatus.CONFLICT, "Ye email kisi aur Google account se linked hai");
        }

        VerificationStatus vs = null;
        if (user.getRole() == Role.INFLUENCER) {
            vs = influencerRepo.findByUserId(user.getId())
                    .map(InfluencerProfile::getVerificationStatus)
                    .orElse(VerificationStatus.PENDING);
        }
        return toResponse(user, vs);
    }

    // ---------- new user ----------
    private AuthResponse signupNew(GoogleLoginRequest req, GoogleUser g, String email, String clientIp) {
        Role role = req.role();
        if (role == null) {
            // Frontend is status par role-picker dikhayega
            throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "ROLE_REQUIRED");
        }
        if (role == Role.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ye role signup se nahi ban sakta");
        }
        if (req.city() == null || req.city().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "City zaroori hai");
        }
        if (role == Role.SHOPKEEPER && (req.shopName() == null || req.shopName().isBlank())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Shop name zaroori hai");
        }

        // Naya account banane par signup wali IP limit bhi lagegi
        rateLimitService.check(RateLimitRule.SIGNUP_IP, clientIp);

        User user = new User();
        user.setName(displayName(g, email));
        user.setEmail(email);
        user.setGoogleSub(g.sub());
        user.setPasswordHash(null);
        user.setRole(role);
        user.setEmailVerified(true);                       // Google ne email verify kiya hua hai
        userRepo.save(user);
        final User created = user;
        notifier.afterCommit(() -> emailService.sendWelcome(created.getEmail(), created.getName(), role.name()));

        if (role == Role.SHOPKEEPER) {
            ShopkeeperProfile sp = new ShopkeeperProfile();
            sp.setUser(user);
            sp.setShopName(req.shopName().trim());
            sp.setCity(CityUtil.normalize(req.city()));
            shopkeeperRepo.save(sp);
            return toResponse(user, null);
        }

        InfluencerProfile ip = new InfluencerProfile();
        ip.setUser(user);
        ip.setCity(CityUtil.normalize(req.city()));
        ip.setBio(blankToNull(req.bio()));
        ip.setInstagramUrl(blankToNull(req.instagramUrl()));
        ip.setYoutubeUrl(blankToNull(req.youtubeUrl()));
        ip.setFollowersCount(req.followersCount());
        ip.setFeePerVideo(req.feePerVideo());
        ip.setVerificationStatus(VerificationStatus.PENDING);
        influencerRepo.save(ip);
        return toResponse(user, VerificationStatus.PENDING);
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private String displayName(GoogleUser g, String email) {
        String name = (g.name() == null || g.name().isBlank())
                ? email.substring(0, email.indexOf('@'))
                : g.name().trim();
        return name.length() > 100 ? name.substring(0, 100) : name;
    }

    private AuthResponse toResponse(User u, VerificationStatus vs) {
        return new AuthResponse(jwtService.generateToken(u), "Bearer",
                u.getId(), u.getName(), u.getEmail(), u.getRole().name(),
                vs == null ? null : vs.name());
    }
}