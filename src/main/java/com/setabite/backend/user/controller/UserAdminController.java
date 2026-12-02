package com.setabite.backend.user.controller;

import com.setabite.backend.user.service.UserAdminService;
import com.setabite.backend.user.dto.AdminUserDtos.*;
import com.setabite.backend.user.enums.Role;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class UserAdminController {

    private final UserAdminService service;

    // GET /api/admin/users?role=INFLUENCER&enabled=true&q=rahul&page=0&size=20
    @GetMapping
    public Page<AdminUserView> list(@RequestParam(required = false) Role role,
                                    @RequestParam(required = false) Boolean enabled,
                                    @RequestParam(required = false) String q,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        return service.list(role, enabled, q,
                PageRequest.of(page, Math.min(size, 50), Sort.by("createdAt").descending()));
    }

    @GetMapping("/{id}")
    public AdminUserView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping("/{id}/disable")
    public AdminUserView disable(@PathVariable UUID id,
                                 @Valid @RequestBody DisableUserRequest body,
                                 Authentication auth) {
        return service.disable(id, (UUID) auth.getPrincipal(), body.reason());
    }

    @PostMapping("/{id}/enable")
    public AdminUserView enable(@PathVariable UUID id) {
        return service.enable(id);
    }
}