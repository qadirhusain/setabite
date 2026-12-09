package com.setabite.backend.influencer.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.util.CityUtil;
import com.setabite.backend.common.util.PhotoUrls;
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

        String city = CityUtil.normalize(req.city());
        String instagram = blankToNull(req.instagramUrl());
        String youtube = blankToNull(req.youtubeUrl());

        boolean cityChanged = !CityUtil.same(p.getCity(), city);
        boolean linksChanged = !Objects.equals(p.getInstagramUrl(), instagram)
                || !Objects.equals(p.getYoutubeUrl(), youtube);
        boolean followersChanged = followersChangedALot(p.getFollowersCount(), req.followersCount());
        boolean verifiedFactsChanged = cityChanged || linksChanged || followersChanged;

        // Review ke dauran wo cheezein badli nahi ja sakti jo admin abhi check kar raha hai
        if (p.getVerificationStatus() == VerificationStatus.PENDING && verifiedFactsChanged) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Profile review mein hai, abhi city, social links aur followers badle nahi ja sakte");
        }

        p.getUser().setName(req.name().trim());
        p.setCity(city);
        p.setBio(blankToNull(req.bio()));
        p.setInstagramUrl(instagram);
        p.setYoutubeUrl(youtube);
        p.setFollowersCount(req.followersCount());
        p.setFeePerVideo(req.feePerVideo());

        if (p.getVerificationStatus() == VerificationStatus.VERIFIED && verifiedFactsChanged) {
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

    /** Followers 25% se zyada upar/neeche gaye to dobara verify (chhoti natural growth par nahi) */
    private boolean followersChangedALot(Integer oldV, Integer newV) {
        if (Objects.equals(oldV, newV)) return false;
        if (oldV == null || newV == null || oldV == 0) return true;
        return Math.abs((long) newV - oldV) * 4 > oldV;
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
                p.getRejectionReason(), p.getVerifiedAt(), p.getPhotoKey() != null, PhotoUrls.influencer(p));
    }
}
