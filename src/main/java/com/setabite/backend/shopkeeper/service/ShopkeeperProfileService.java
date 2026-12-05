package com.setabite.backend.shopkeeper.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.util.CityUtil;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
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
public class ShopkeeperProfileService {

    private final ShopkeeperProfileRepository repo;

    @Transactional(readOnly = true)
    public ShopkeeperProfileView view(UUID userId) {
        return toView(repo.findByUserId(userId).orElseThrow(this::notFound));
    }

    @Transactional
    public ShopkeeperProfileView update(UUID userId, UpdateShopkeeperRequest req) {
        ShopkeeperProfile s = repo.findByUserIdForUpdate(userId).orElseThrow(this::notFound);

        String city = CityUtil.normalize(req.city());
        String address = blankToNull(req.address());

        boolean locationChanged =
                !CityUtil.same(s.getCity(), city)
                        || !Objects.equals(s.getAddress(), address);

        boolean underReview = s.getVerificationStatus() == VerificationStatus.PENDING
                && s.getSubmittedAt() != null;
        if (underReview && locationChanged) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Review ke dauran city ya address nahi badal sakte");
        }

        s.getUser().setName(req.ownerName().trim());
        s.setShopName(req.shopName().trim());
        s.setCity(city);
        s.setAddress(address);
        s.setMapsUrl(blankToNull(req.mapsUrl()));

        if (s.getVerificationStatus() == VerificationStatus.VERIFIED && locationChanged) {
            s.setVerificationStatus(VerificationStatus.PENDING);
            s.setSubmittedAt(null);
            s.setRejectionReason(null);
            s.setVerifiedBy(null);
            s.setVerifiedAt(null);
        }
        return toView(s);
    }

    private String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Shop profile nahi mila");
    }

    private ShopkeeperProfileView toView(ShopkeeperProfile s) {
        return new ShopkeeperProfileView(s.getId(), s.getUser().getName(), s.getUser().getEmail(),
                s.getShopName(), s.getCity(), s.getAddress(), s.getMapsUrl(),
                s.getVerificationStatus(), s.getSubmittedAt() != null, s.getRejectionReason());
    }
}