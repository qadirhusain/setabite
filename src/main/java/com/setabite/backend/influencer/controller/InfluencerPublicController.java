package com.setabite.backend.influencer.controller;

import com.setabite.backend.common.util.Paging;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.util.PhotoUrls;
import com.setabite.backend.influencer.dto.InfluencerDtos.*;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.enums.VerificationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "newest") String sort) {

        UUID userId = (UUID) auth.getPrincipal();
        String city = shopkeeperRepo.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop profile nahi mila"))
                .getCity();

        return influencerRepo.findListable(
                        VerificationStatus.VERIFIED, city,
                        Paging.of(page, size, sortFor(sort)))
                .map(p -> new PublicInfluencerView(p.getId(), p.getUser().getName(), p.getCity(),
                        p.getBio(), p.getInstagramUrl(), p.getYoutubeUrl(),
                        p.getFollowersCount(), p.getFeePerVideo(), PhotoUrls.influencer(p)));
    }

    /** Whitelist: priceAsc, priceDesc, followersDesc, newest (default). Unknown value -> 400. */
    private static Sort sortFor(String key) {
        Sort.Order tie = Sort.Order.asc("id");
        return switch (key) {
            case "newest" -> Sort.by(Sort.Order.desc("createdAt"), tie);
            case "priceAsc" -> Sort.by(Sort.Order.asc("feePerVideo").nullsLast(), tie);
            case "priceDesc" -> Sort.by(Sort.Order.desc("feePerVideo").nullsLast(), tie);
            case "followersDesc" -> Sort.by(Sort.Order.desc("followersCount").nullsLast(), tie);
            default -> throw new ApiException(HttpStatus.BAD_REQUEST,
                    "sort galat hai. Allowed: newest, priceAsc, priceDesc, followersDesc");
        };
    }
}
