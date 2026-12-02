package com.setabite.backend.payment.repository;

import com.setabite.backend.payment.entity.WebhookEvent;
import com.setabite.backend.payment.enums.WebhookStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {

    Optional<WebhookEvent> findByEventId(String eventId);

    @Query(value = "select * from payment_webhook_events where id = :id for update skip locked", nativeQuery = true)
    Optional<WebhookEvent> lockSkipLocked(UUID id);

    /** Retry layak events: RECEIVED/FAILED jinka time aa gaya, ya PROCESSING mein atke (crash) */
    @Query("select e.id from WebhookEvent e where " +
            "(e.status in :retryable and e.nextAttemptAt <= :now) " +
            "or (e.status = :processing and e.lockedAt < :staleBefore) " +
            "order by e.receivedAt")
    List<UUID> findRetryableIds(Collection<WebhookStatus> retryable, WebhookStatus processing,
                                Instant now, Instant staleBefore, Pageable pageable);

    Page<WebhookEvent> findByStatus(WebhookStatus status, Pageable pageable);

    @Transactional
    @Modifying
    @Query("delete from WebhookEvent e where e.status in :statuses and e.receivedAt < :before")
    int deleteOld(Collection<WebhookStatus> statuses, Instant before);
}
