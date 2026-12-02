package com.setabite.backend.influencer.controller;

import com.setabite.backend.influencer.service.InfluencerProfileService;
import com.setabite.backend.user.dto.ProfileDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/influencer/profile")
@PreAuthorize("hasRole('INFLUENCER')")
@RequiredArgsConstructor
public class InfluencerProfileController {

    private final InfluencerProfileService service;

    @GetMapping
    public InfluencerProfileView view(Authentication auth) {
        return service.view((UUID) auth.getPrincipal());
    }

    @PutMapping
    public InfluencerProfileView update(@Valid @RequestBody UpdateInfluencerRequest req,
                                        Authentication auth) {
        return service.update((UUID) auth.getPrincipal(), req);
    }

    @PostMapping("/resubmit")
    public InfluencerProfileView resubmit(Authentication auth) {
        return service.resubmit((UUID) auth.getPrincipal());
    }
}