package com.setabite.backend.hiring.controller;

import com.setabite.backend.hiring.service.HireService;
import com.setabite.backend.hiring.dto.HiringDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/shopkeeper")
@PreAuthorize("hasRole('SHOPKEEPER')")
@RequiredArgsConstructor
public class HireController {

    private final HireService service;

    @PostMapping("/orders/{orderId}/hires")
    @ResponseStatus(HttpStatus.CREATED)
    public HireView create(@PathVariable UUID orderId,
                           @Valid @RequestBody CreateHireRequest req,
                           Authentication auth) {
        return service.create((UUID) auth.getPrincipal(), orderId, req);
    }

    @GetMapping("/orders/{orderId}/hires")
    public List<HireView> forOrder(@PathVariable UUID orderId, Authentication auth) {
        return service.forOrder((UUID) auth.getPrincipal(), orderId);
    }

    @PostMapping("/hires/{hireId}/cancel")
    public HireView cancel(@PathVariable UUID hireId, Authentication auth) {
        return service.cancel((UUID) auth.getPrincipal(), hireId);
    }
}