package com.setabite.backend.influencer.controller;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.user.enums.VerificationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.setabite.backend.influencer.dto.InfluencerDtos.*;

import java.util.*;

@RestController
@RequestMapping("/api/influencers")
@RequiredArgsConstructor
public class InfluencerPublicController {

    private final InfluencerProfileRepository influencerRepo;
    private final ShopkeeperProfileRepository shopkeeperRepo;

    // Shopkeeper ki apni city ke VERIFIED influencers
    @GetMapping
    @PreAuthorize("hasRole('SHOPKEEPER')")
    public Page<PublicInfluencerView> listForMyCity(
            Authentication auth,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        UUID userId = (UUID) auth.getPrincipal();
        String city = shopkeeperRepo.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop profile nahi mila"))
                .getCity();

        return influencerRepo.findListable(
                        VerificationStatus.VERIFIED, city,
                        PageRequest.of(page, Math.min(size, 50), Sort.by("createdAt").descending()))
                .map(p -> new PublicInfluencerView(p.getId(), p.getUser().getName(), p.getCity(),
                        p.getBio(), p.getInstagramUrl(), p.getYoutubeUrl(),
                        p.getFollowersCount(), p.getFeePerVideo()));
    }
}
