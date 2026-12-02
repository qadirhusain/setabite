package com.setabite.backend.hiring.controller;

import com.setabite.backend.hiring.dto.HiringDtos.PlanView;
import com.setabite.backend.hiring.service.PlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/plans")
@RequiredArgsConstructor
public class PlanController {

    private final PlanService service;

    @GetMapping
    public List<PlanView> list() {
        return service.listActive();
    }
}