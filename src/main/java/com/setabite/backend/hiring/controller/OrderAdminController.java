package com.setabite.backend.hiring.controller;

import com.setabite.backend.common.util.Paging;
import com.setabite.backend.hiring.dto.HiringDtos.AdminOrderView;
import com.setabite.backend.hiring.dto.HiringDtos.ConfirmPaymentRequest;
import jakarta.validation.Valid;
import com.setabite.backend.hiring.enums.OrderStatus;
import com.setabite.backend.hiring.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/orders")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class OrderAdminController {

    private final OrderService service;

    // GET /api/admin/orders?status=PENDING_PAYMENT&page=0&size=20
    @GetMapping
    public Page<AdminOrderView> list(
            @RequestParam(defaultValue = "PENDING_PAYMENT") OrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(status,
                Paging.of(page, size, Sort.by("createdAt").ascending()));
    }

    @PostMapping("/{orderId}/confirm-payment")
    public AdminOrderView confirmPayment(@PathVariable UUID orderId,
                                         @Valid @RequestBody ConfirmPaymentRequest req,
                                         Authentication auth) {
        return service.confirmPayment(orderId, (UUID) auth.getPrincipal(), req);
    }
}