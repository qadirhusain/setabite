package com.setabite.backend.shopkeeper.controller;

import com.setabite.backend.common.util.FileResponses;
import com.setabite.backend.shopkeeper.service.ShopAdminService;import com.setabite.backend.shopkeeper.dto.ShopDtos.*;
import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/shops")
@PreAuthorize("hasRole('ADMIN')")
public class ShopAdminController {

    private final ShopAdminService service;

    public ShopAdminController(ShopAdminService service) {
        this.service = service;
    }

    // GET /api/admin/shops?status=PENDING&page=0&size=20  (purani request pehle)
    @GetMapping
    public Page<AdminShopView> list(@RequestParam(defaultValue = "PENDING") VerificationStatus status,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        return service.list(status,
                PageRequest.of(page, Math.min(size, 50), Sort.by("submittedAt").ascending()));
    }

    @GetMapping("/documents/{docId}/file")
    public ResponseEntity<Resource> file(@PathVariable UUID docId) {
        return FileResponses.inline(service.openDocument(docId));
    }

    @PostMapping("/{shopId}/approve")
    public AdminShopView approve(@PathVariable UUID shopId, Authentication auth) {
        return service.approve(shopId, (UUID) auth.getPrincipal());
    }

    @PostMapping("/{shopId}/reject")
    public AdminShopView reject(@PathVariable UUID shopId,
                                @Valid @RequestBody RejectRequest body,
                                Authentication auth) {
        return service.reject(shopId, (UUID) auth.getPrincipal(), body.reason());
    }
}
