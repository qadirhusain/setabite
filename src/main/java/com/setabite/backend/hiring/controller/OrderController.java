package com.setabite.backend.hiring.controller;

import com.setabite.backend.hiring.dto.HiringDtos.*;
import com.setabite.backend.hiring.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/shopkeeper/orders")
@PreAuthorize("hasRole('SHOPKEEPER')")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderView create(@Valid @RequestBody CreateOrderRequest req, Authentication auth) {
        return service.create((UUID) auth.getPrincipal(), req.planId());
    }

    @GetMapping
    public List<OrderView> mine(Authentication auth) {
        return service.mine((UUID) auth.getPrincipal());
    }

    @PostMapping("/{orderId}/cancel")
    public OrderView cancel(@PathVariable UUID orderId, Authentication auth) {
        return service.cancel((UUID) auth.getPrincipal(), orderId);
    }
}