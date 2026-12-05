package com.setabite.backend.influencer.controller;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.util.Paging;
import com.setabite.backend.influencer.dto.InfluencerDtos.*;
import com.setabite.backend.influencer.service.InfluencerAdminService;
import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/influencers")
@PreAuthorize("hasRole('ADMIN')")
public class InfluencerAdminController {

    private final InfluencerAdminService service;

    public InfluencerAdminController(InfluencerAdminService service) {
        this.service = service;
    }

    // GET /api/admin/influencers?status=PENDING&page=0&size=20
    @GetMapping
    public Page<AdminInfluencerView> list(
            @RequestParam(defaultValue = "PENDING") VerificationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "oldest") String sort) {
        Sort order = switch (sort) {
            case "oldest" -> Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));
            case "newest" -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
            case "city" -> Sort.by(Sort.Order.asc("city"), Sort.Order.asc("createdAt"), Sort.Order.asc("id"));
            case "priceAsc" -> Sort.by(Sort.Order.asc("feePerVideo").nullsLast(), Sort.Order.asc("id"));
            case "priceDesc" -> Sort.by(Sort.Order.desc("feePerVideo").nullsLast(), Sort.Order.asc("id"));
            default -> throw new ApiException(HttpStatus.BAD_REQUEST,
                    "sort galat hai. Allowed: oldest, newest, city, priceAsc, priceDesc");
        };
        return service.listByStatus(status, Paging.of(page, size, order));
    }

    @PostMapping("/{profileId}/approve")
    public AdminInfluencerView approve(@PathVariable UUID profileId, Authentication auth) {
        return service.approve(profileId, (UUID) auth.getPrincipal());
    }

    @PostMapping("/{profileId}/reject")
    public AdminInfluencerView reject(@PathVariable UUID profileId,
                                      @Valid @RequestBody RejectRequest body,
                                      Authentication auth) {
        return service.reject(profileId, (UUID) auth.getPrincipal(), body.reason());
    }
}
