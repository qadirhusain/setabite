package com.setabite.backend.influencer.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.influencer.entity.InfluencerProfile;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.user.dto.ProfileDtos.*;
import com.setabite.backend.user.enums.VerificationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InfluencerProfileService {

    private final InfluencerProfileRepository repo;

    @Transactional(readOnly = true)
    public InfluencerProfileView view(UUID userId) {
        return toView(repo.findByUserId(userId).orElseThrow(this::notFound));
    }

    @Transactional
    public InfluencerProfileView update(UUID userId, UpdateInfluencerRequest req) {
        InfluencerProfile p = repo.findByUserIdForUpdate(userId).orElseThrow(this::notFound);

        String city = req.city().trim();
        String instagram = blankToNull(req.instagramUrl());
        String youtube = blankToNull(req.youtubeUrl());

        boolean needsReverification =
                !p.getCity().equalsIgnoreCase(city)
                        || !Objects.equals(p.getInstagramUrl(), instagram)
                        || !Objects.equals(p.getYoutubeUrl(), youtube);

        p.getUser().setName(req.name().trim());
        p.setCity(city);
        p.setBio(blankToNull(req.bio()));
        p.setInstagramUrl(instagram);
        p.setYoutubeUrl(youtube);
        p.setFollowersCount(req.followersCount());
        p.setFeePerVideo(req.feePerVideo());

        if (p.getVerificationStatus() == VerificationStatus.VERIFIED && needsReverification) {
            moveToPending(p);
        }
        return toView(p);
    }

    @Transactional
    public InfluencerProfileView resubmit(UUID userId) {
        InfluencerProfile p = repo.findByUserIdForUpdate(userId).orElseThrow(this::notFound);

        switch (p.getVerificationStatus()) {
            case REJECTED -> moveToPending(p);
            case PENDING -> throw new ApiException(HttpStatus.CONFLICT,
                    "Aapka profile pehle se review mein hai");
            case VERIFIED -> throw new ApiException(HttpStatus.CONFLICT,
                    "Aapka profile pehle se verified hai");
        }
        return toView(p);
    }

    private void moveToPending(InfluencerProfile p) {
        p.setVerificationStatus(VerificationStatus.PENDING);
        p.setRejectionReason(null);
        p.setVerifiedBy(null);
        p.setVerifiedAt(null);
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Influencer profile nahi mila");
    }

    private InfluencerProfileView toView(InfluencerProfile p) {
        return new InfluencerProfileView(p.getId(), p.getUser().getName(), p.getUser().getEmail(),
                p.getCity(), p.getBio(), p.getInstagramUrl(), p.getYoutubeUrl(),
                p.getFollowersCount(), p.getFeePerVideo(), p.getVerificationStatus(),
                p.getRejectionReason(), p.getVerifiedAt());
    }
}