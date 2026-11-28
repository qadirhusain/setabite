package com.setabite.backend.hiring;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PlanRepository extends JpaRepository<Plan, UUID> {

    List<Plan> findByActiveTrueOrderByPriceAsc();

    List<Plan> findAllByOrderByCreatedAtDesc();
}