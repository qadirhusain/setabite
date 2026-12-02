package com.setabite.backend.hiring.controller;

import com.setabite.backend.hiring.dto.HiringDtos.*;
import com.setabite.backend.hiring.service.PlanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/plans")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class PlanAdminController {

    private final PlanService service;

    @GetMapping
    public List<PlanView> list() {
        return service.listAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PlanView create(@Valid @RequestBody PlanRequest req) {
        return service.create(req);
    }

    @PutMapping("/{id}")
    public PlanView update(@PathVariable UUID id, @Valid @RequestBody PlanRequest req) {
        return service.update(id, req);
    }
}