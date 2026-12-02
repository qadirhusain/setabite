package com.setabite.backend.admin.controller;

import com.setabite.backend.admin.service.AdminStatsService;
import com.setabite.backend.admin.service.AdminStatsService.StatsView;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/stats")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminStatsController {

    private final AdminStatsService service;

    @GetMapping
    public StatsView stats() {
        return service.stats();
    }
}