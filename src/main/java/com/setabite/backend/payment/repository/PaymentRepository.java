package com.setabite.backend.payment.repository;

import com.setabite.backend.payment.entity.Payment;
import com.setabite.backend.payment.enums.Disposition;
import com.setabite.backend.payment.enums.PaymentPurpose;
import com.setabite.backend.payment.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByRazorpayPaymentId(String razorpayPaymentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> findByIdForUpdate(UUID id);

    /** Multi-instance deploy mein ek hi instance ko kaam mile; doosra skip kar de */
    @Query(value = "select * from payments where id = :id for update skip locked", nativeQuery = true)
    Optional<Payment> lockSkipLocked(UUID id);

    @Query("select p.id from Payment p where p.capturePending = true and p.nextActionAt <= :now order by p.nextActionAt")
    List<UUID> findDueCaptureIds(Instant now, Pageable pageable);

    List<Payment> findByOrderIdOrderByCreatedAtAsc(UUID orderId);

    Optional<Payment> findFirstByOrderIdAndPurposeOrderByCreatedAtDesc(UUID orderId, PaymentPurpose purpose);

    Optional<Payment> findFirstByHireIdOrderByCreatedAtDesc(UUID hireId);

    /** Capture queue mein payment hai: order expire/cancel nahi karna chahiye */
    boolean existsByOrderIdAndPurposeAndCapturePendingTrue(UUID orderId, PaymentPurpose purpose);

    List<Payment> findByHireIdOrderByCreatedAtAsc(UUID hireId);

    @Query("select p from Payment p where p.orderId in " +
            "(select o.id from PlanOrder o where o.shop.user.id = :userId) order by p.createdAt desc")
    List<Payment> findMine(UUID userId);

    Page<Payment> findByStatus(PaymentStatus status, Pageable pageable);

    Page<Payment> findByDisposition(Disposition disposition, Pageable pageable);
}
