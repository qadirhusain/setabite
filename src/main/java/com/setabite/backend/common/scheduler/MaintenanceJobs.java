package com.setabite.backend.common.scheduler;

import com.setabite.backend.auth.repository.EmailOtpRepository;
import com.setabite.backend.security.repository.RevokedTokenRepository;
import com.setabite.backend.user.enums.Role;
import com.setabite.backend.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/** Roz raat ki safai: expire OTP, purane revoked tokens, aur 7 din se unverified accounts */
@Component
public class MaintenanceJobs {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceJobs.class);

    private final EmailOtpRepository otpRepo;
    private final RevokedTokenRepository revokedRepo;
    private final UserRepository userRepo;

    public MaintenanceJobs(EmailOtpRepository otpRepo, RevokedTokenRepository revokedRepo, UserRepository userRepo) {
        this.otpRepo = otpRepo;
        this.revokedRepo = revokedRepo;
        this.userRepo = userRepo;
    }

    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public void cleanup() {
        Instant now = Instant.now();
        int otps = otpRepo.deleteExpired(now.minus(Duration.ofDays(1)));
        int tokens = revokedRepo.deleteExpired(now);
        int users = userRepo.deleteStaleUnverified(now.minus(Duration.ofDays(7)), Role.ADMIN);
        log.info("Cleanup: {} OTP, {} revoked token, {} unverified user hataye", otps, tokens, users);
    }
}
