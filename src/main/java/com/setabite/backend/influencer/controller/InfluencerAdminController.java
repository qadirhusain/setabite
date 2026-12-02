package com.setabite.backend.influencer.controller;

import com.setabite.backend.influencer.service.InfluencerAdminService;
import com.setabite.backend.influencer.dto.InfluencerDtos.*;
import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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
            @RequestParam(defaultValue = "20") int size) {
        size = Math.min(size, 50);
        return service.listByStatus(status,
                PageRequest.of(page, size, Sort.by("createdAt").ascending()));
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
