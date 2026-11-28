package com.setabite.backend.hiring;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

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
}