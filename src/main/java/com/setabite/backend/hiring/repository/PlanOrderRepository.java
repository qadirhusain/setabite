package com.setabite.backend.hiring.repository;

import com.setabite.backend.hiring.entity.PlanOrder;
import com.setabite.backend.hiring.enums.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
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

    /** Free plan har shop ko sirf ek baar */
    @Query("select count(o) > 0 from PlanOrder o where o.shop.id = :shopId and o.plan.id = :planId " +
            "and o.paymentMethod = com.setabite.backend.payment.enums.PaymentMethod.FREE")
    boolean hasFreeOrder(UUID shopId, UUID planId);

    // ---------- payments ----------
    Optional<PlanOrder> findByRazorpayOrderId(String razorpayOrderId);

    /** Ownership check ke saath (sirf scalar fields padhne ke liye, lazy load nahi) */
    @Query("select o from PlanOrder o where o.id = :id and o.shop.user.id = :userId")
    Optional<PlanOrder> findOwned(UUID id, UUID userId);

    @Query("select o from PlanOrder o where o.shop.id = :shopId and o.plan.id = :planId " +
            "and o.status = :status order by o.createdAt desc")
    List<PlanOrder> findByShopAndPlanAndStatus(UUID shopId, UUID planId, OrderStatus status);

    /** Time se expire hone layak pending orders */
    @Query("select o.id from PlanOrder o where o.status = :status and o.expiresAt < :now order by o.expiresAt")
    List<UUID> findStaleIds(OrderStatus status, Instant now, Pageable pageable);

    /** Webhook miss hone par Razorpay se status mila lene layak orders */
    @Query("select o.id from PlanOrder o where o.status = :status and o.razorpayOrderId is not null " +
            "and o.createdAt > :createdAfter and o.createdAt < :createdBefore " +
            "and (o.lastReconciledAt is null or o.lastReconciledAt < :reconciledBefore) " +
            "order by o.createdAt")
    List<UUID> findReconcilableIds(OrderStatus status, Instant createdAfter, Instant createdBefore,
                                   Instant reconciledBefore, Pageable pageable);

    @Transactional
    @Modifying
    @Query("update PlanOrder o set o.lastReconciledAt = :now where o.id = :id")
    int touchReconciled(UUID id, Instant now);

    // ---------- homepage rank: (shopId, paid orders count) ----------
    @Query("select o.shop.id, count(o) from PlanOrder o where o.paidAt > :since group by o.shop.id")
    List<Object[]> paidCountsSince(Instant since);
}
