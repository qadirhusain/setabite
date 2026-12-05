package com.setabite.backend.home.controller;

import com.setabite.backend.home.dto.HomeDtos.*;
import com.setabite.backend.home.service.HomeService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/home")
@RequiredArgsConstructor
public class HomeController {

    private final HomeService homeService;

    /** Bina login (SecurityConfig mein permitAll) */
    @GetMapping("/public")
    public PublicHomeResponse publicHome() {
        return homeService.forPublic();
    }

    @GetMapping("/shop")
    @PreAuthorize("hasRole('SHOPKEEPER')")
    public ShopHomeResponse shopHome(Authentication auth) {
        return homeService.forShopkeeper((UUID) auth.getPrincipal());
    }

    @GetMapping("/influencer")
    @PreAuthorize("hasRole('INFLUENCER')")
    public InfluencerHomeResponse influencerHome(Authentication auth) {
        return homeService.forInfluencer((UUID) auth.getPrincipal());
    }
}
