package com.setabite.backend.hiring.repository;

import com.setabite.backend.hiring.entity.HireRequest;
import com.setabite.backend.hiring.enums.ExtraFeeStatus;
import com.setabite.backend.hiring.enums.HireStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HireRequestRepository extends JpaRepository<HireRequest, UUID> {

    @Query("select h from HireRequest h where h.order.id = :orderId order by h.createdAt desc")
    List<HireRequest> findByOrder(UUID orderId);

    @Query("select h from HireRequest h where h.influencer.user.id = :userId order by h.createdAt desc")
    List<HireRequest> findIncoming(UUID userId);

    @Query("select coalesce(sum(h.videoCount), 0L) from HireRequest h " +
            "where h.order.id = :orderId and h.status in :statuses")
    long videosUsed(UUID orderId, Collection<HireStatus> statuses);

    @Query("select count(h) from HireRequest h where h.order.id = :orderId " +
            "and h.influencer.id = :influencerId and h.status in :statuses")
    long countActive(UUID orderId, UUID influencerId, Collection<HireStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from HireRequest h where h.id = :id")
    Optional<HireRequest> findByIdForUpdate(UUID id);

    Page<HireRequest> findByStatus(HireStatus status, Pageable pageable);

    long countByStatus(HireStatus status);

    // ---------- payments (extra fee) ----------
    Optional<HireRequest> findByRazorpayOrderId(String razorpayOrderId);

    @Query("select h from HireRequest h where h.id = :id and h.order.shop.user.id = :userId")
    Optional<HireRequest> findOwnedHire(UUID id, UUID userId);

    @Query("select h from HireRequest h where h.order.id = :orderId and h.status in :statuses")
    List<HireRequest> findActiveByOrder(UUID orderId, Collection<HireStatus> statuses);

    @Query("select h.id from HireRequest h where h.status = :status and h.extraFeeStatus = :extraStatus " +
            "and h.razorpayOrderId is not null and h.createdAt > :createdAfter " +
            "and (h.lastReconciledAt is null or h.lastReconciledAt < :reconciledBefore) order by h.createdAt")
    List<UUID> findReconcilableIds(HireStatus status, ExtraFeeStatus extraStatus, Instant createdAfter,
                                   Instant reconciledBefore, Pageable pageable);

    @Transactional
    @Modifying
    @Query("update HireRequest h set h.lastReconciledAt = :now where h.id = :id")
    int touchReconciled(UUID id, Instant now);

    // ---------- homepage rank: pichhle din mein kitni requests accept hui (influencerId, count) ----------
    @Query("select h.influencer.id, count(h) from HireRequest h where h.status = :status " +
            "and h.decidedAt > :since group by h.influencer.id")
    List<Object[]> acceptedCountsSince(HireStatus status, Instant since);
}
