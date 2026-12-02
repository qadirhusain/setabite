package com.setabite.backend.hiring.controller;

import com.setabite.backend.hiring.service.HireService;
import com.setabite.backend.hiring.dto.HiringDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/influencer/hires")
@PreAuthorize("hasRole('INFLUENCER')")
@RequiredArgsConstructor
public class InfluencerHireController {

    private final HireService service;

    @GetMapping
    public List<InfluencerHireView> incoming(Authentication auth) {
        return service.incoming((UUID) auth.getPrincipal());
    }

    @PostMapping("/{hireId}/accept")
    public InfluencerHireView accept(@PathVariable UUID hireId, Authentication auth) {
        return service.accept((UUID) auth.getPrincipal(), hireId);
    }

    @PostMapping("/{hireId}/reject")
    public InfluencerHireView reject(@PathVariable UUID hireId,
                                     @Valid @RequestBody RejectHireRequest body,
                                     Authentication auth) {
        return service.reject((UUID) auth.getPrincipal(), hireId, body.reason());
    }
}