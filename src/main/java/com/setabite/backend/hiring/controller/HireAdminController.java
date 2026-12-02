package com.setabite.backend.hiring.controller;

import com.setabite.backend.hiring.service.HireService;
import com.setabite.backend.hiring.enums.HireStatus;
import com.setabite.backend.hiring.dto.HiringDtos.AdminHireView;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/hires")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class HireAdminController {

    private final HireService service;

    // GET /api/admin/hires?status=REQUESTED&page=0&size=20
    @GetMapping
    public Page<AdminHireView> list(@RequestParam(defaultValue = "REQUESTED") HireStatus status,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        return service.adminList(status,
                PageRequest.of(page, Math.min(size, 50), Sort.by("createdAt").descending()));
    }
}