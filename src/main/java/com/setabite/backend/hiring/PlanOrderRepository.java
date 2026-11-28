package com.setabite.backend.hiring;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlanOrderRepository extends JpaRepository<PlanOrder, UUID> {

    @Query("select o from PlanOrder o where o.shop.user.id = :userId order by o.createdAt desc")
    List<PlanOrder> findMine(UUID userId);

    Page<PlanOrder> findByStatus(OrderStatus status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PlanOrder o where o.id = :id")
    Optional<PlanOrder> findByIdForUpdate(UUID id);

    long countByStatus(OrderStatus status);
}