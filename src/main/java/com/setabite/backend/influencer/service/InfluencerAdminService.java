package com.setabite.backend.influencer.service;

import com.setabite.backend.common.email.EmailService;
import com.setabite.backend.common.email.NotificationService;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.influencer.dto.InfluencerDtos.*;
import com.setabite.backend.influencer.entity.InfluencerProfile;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.user.enums.VerificationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InfluencerAdminService {

    private final InfluencerProfileRepository repo;
    private final EmailService emailService;
    private final NotificationService notifier;

    @Transactional(readOnly = true)
    public Page<AdminInfluencerView> listByStatus(VerificationStatus status, Pageable pageable) {
        return repo.findByVerificationStatus(status, pageable).map(this::toAdminView);
    }

    /** Approve sirf PENDING profile ka: REJECTED ko pehle influencer resubmit karega */
    @Transactional
    public AdminInfluencerView approve(UUID profileId, UUID adminId) {
        InfluencerProfile p = find(profileId);
        if (p.getVerificationStatus() != VerificationStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "Sirf pending profile approve ho sakta hai");
        }
        p.setVerificationStatus(VerificationStatus.VERIFIED);
        p.setRejectionReason(null);
        p.setVerifiedBy(adminId);
        p.setVerifiedAt(Instant.now());

        String to = p.getUser().getEmail(), name = p.getUser().getName();
        notifier.afterCommit(() -> emailService.sendVerificationDecision(to, name, "influencer profile", true, null));
        return toAdminView(p);
    }

    /** Reject PENDING ya VERIFIED (verified ko hataana) profile ka */
    @Transactional
    public AdminInfluencerView reject(UUID profileId, UUID adminId, String reason) {
        InfluencerProfile p = find(profileId);
        if (p.getVerificationStatus() == VerificationStatus.REJECTED) {
            throw new ApiException(HttpStatus.CONFLICT, "Ye profile pehle se reject hai");
        }
        p.setVerificationStatus(VerificationStatus.REJECTED);
        p.setRejectionReason(reason);
        p.setVerifiedBy(adminId);
        p.setVerifiedAt(Instant.now());

        String to = p.getUser().getEmail(), name = p.getUser().getName();
        notifier.afterCommit(() -> emailService.sendVerificationDecision(to, name, "influencer profile", false, reason));
        return toAdminView(p);
    }

    private InfluencerProfile find(UUID id) {
        return repo.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Influencer profile nahi mila"));
    }

    private AdminInfluencerView toAdminView(InfluencerProfile p) {
        return new AdminInfluencerView(p.getId(), p.getUser().getId(), p.getUser().getName(),
                p.getUser().getEmail(), p.getCity(), p.getBio(), p.getInstagramUrl(),
                p.getYoutubeUrl(), p.getFollowersCount(), p.getFeePerVideo(),
                p.getVerificationStatus(), p.getRejectionReason(), p.getCreatedAt(), p.getPhotoKey() != null);
    }
}
