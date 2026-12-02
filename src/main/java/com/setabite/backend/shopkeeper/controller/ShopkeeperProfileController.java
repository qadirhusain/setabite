package com.setabite.backend.shopkeeper.controller;

import com.setabite.backend.shopkeeper.service.ShopkeeperProfileService;
import com.setabite.backend.user.dto.ProfileDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/shopkeeper/profile")
@PreAuthorize("hasRole('SHOPKEEPER')")
@RequiredArgsConstructor
public class ShopkeeperProfileController {

    private final ShopkeeperProfileService service;

    @GetMapping
    public ShopkeeperProfileView view(Authentication auth) {
        return service.view((UUID) auth.getPrincipal());
    }

    @PutMapping
    public ShopkeeperProfileView update(@Valid @RequestBody UpdateShopkeeperRequest req,
                                        Authentication auth) {
        return service.update((UUID) auth.getPrincipal(), req);
    }
}