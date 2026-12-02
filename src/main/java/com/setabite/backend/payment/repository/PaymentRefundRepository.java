package com.setabite.backend.payment.repository;

import com.setabite.backend.payment.entity.PaymentRefund;
import com.setabite.backend.payment.enums.RefundStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRefundRepository extends JpaRepository<PaymentRefund, UUID> {

    Optional<PaymentRefund> findByRazorpayRefundId(String razorpayRefundId);

    @Query(value = "select * from payment_refunds where id = :id for update skip locked", nativeQuery = true)
    Optional<PaymentRefund> lockSkipLocked(UUID id);

    @Query("select r.id from PaymentRefund r where r.status = :status and r.nextAttemptAt <= :now order by r.nextAttemptAt")
    List<UUID> findDueIds(RefundStatus status, Instant now, Pageable pageable);

    @Query("select coalesce(sum(r.amountPaise), 0L) from PaymentRefund r " +
            "where r.paymentId = :paymentId and r.status in :statuses")
    long sumByPaymentAndStatuses(UUID paymentId, Collection<RefundStatus> statuses);

    List<PaymentRefund> findByPaymentIdOrderByCreatedAtAsc(UUID paymentId);

    List<PaymentRefund> findByPaymentIdInOrderByCreatedAtAsc(Collection<UUID> paymentIds);

    Page<PaymentRefund> findByStatus(RefundStatus status, Pageable pageable);
}
