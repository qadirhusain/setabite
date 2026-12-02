package com.setabite.backend.hiring.service;

import com.setabite.backend.hiring.dto.HiringDtos.*;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.hiring.entity.Plan;
import com.setabite.backend.hiring.repository.PlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PlanService {

    private final PlanRepository repo;

    @Transactional(readOnly = true)
    public List<PlanView> listActive() {
        return repo.findByActiveTrueOrderByPriceAsc().stream().map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    public List<PlanView> listAll() {
        return repo.findAllByOrderByCreatedAtDesc().stream().map(this::toView).toList();
    }

    @Transactional
    public PlanView create(PlanRequest req) {
        Plan p = new Plan();
        apply(p, req);
        p.setActive(req.active() == null || req.active());
        repo.save(p);
        return toView(p);
    }

    @Transactional
    public PlanView update(UUID id, PlanRequest req) {
        Plan p = repo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Plan nahi mila"));
        apply(p, req);
        if (req.active() != null) p.setActive(req.active());
        return toView(p);
    }

    private void apply(Plan p, PlanRequest req) {
        p.setName(req.name().trim());
        p.setDescription(req.description() == null || req.description().isBlank()
                ? null : req.description().trim());
        p.setPrice(req.price());
        p.setInfluencerVideos(req.influencerVideos());
    }

    private PlanView toView(Plan p) {
        return new PlanView(p.getId(), p.getName(), p.getDescription(), p.getPrice(),
                p.getInfluencerVideos(), p.isActive());
    }
}