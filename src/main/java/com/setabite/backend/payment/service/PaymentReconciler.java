package com.setabite.backend.payment.service;

import com.setabite.backend.hiring.entity.HireRequest;
import com.setabite.backend.hiring.entity.PlanOrder;
import com.setabite.backend.hiring.enums.ExtraFeeStatus;
import com.setabite.backend.hiring.enums.HireStatus;
import com.setabite.backend.hiring.enums.OrderStatus;
import com.setabite.backend.hiring.repository.HireRequestRepository;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.payment.enums.PaymentPurpose;
import com.setabite.backend.payment.razorpay.RazorpayException;
import com.setabite.backend.payment.razorpay.RazorpayProps;
import com.setabite.backend.payment.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Safety net: webhook miss ho jaye (server down, 24 ghante se zyada fail, URL galat) to yahan se payments Razorpay se
 * kheench kar sync hote hain. Saath mein pending orders ko time par EXPIRE karta hai
 * (Razorpay orders khud expire nahi hote).
 */
@Service
public class PaymentReconciler {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconciler.class);
    private static final int BATCH = 20;

    private final PlanOrderRepository orderRepo;
    private final HireRequestRepository hireRepo;
    private final PaymentRepository payRepo;
    private final PaymentSyncService sync;
    private final RazorpayProps props;
    private final TransactionTemplate tx;

    public PaymentReconciler(PlanOrderRepository orderRepo, HireRequestRepository hireRepo,
                             PaymentRepository payRepo, PaymentSyncService sync, RazorpayProps props,
                             PlatformTransactionManager ptm) {
        this.orderRepo = orderRepo;
        this.hireRepo = hireRepo;
        this.payRepo = payRepo;
        this.sync = sync;
        this.props = props;
        this.tx = new TransactionTemplate(ptm);
    }

    /**
     * API calls kam rakhne ke liye do tier: naye (1 ghante se kam) orders har 3 minute, purane har 2 ghante.
     * Hires (extra fee): har 10 minute, 7 din tak.
     */
    public void reconcilePending() {
        if (!props.isEnabled()) return;
        Instant now = Instant.now();
        try {
            for (UUID id : orderRepo.findReconcilableIds(OrderStatus.PENDING_PAYMENT,
                    now.minus(Duration.ofHours(1)), now.plus(Duration.ofMinutes(1)),
                    now.minus(Duration.ofMinutes(3)), PageRequest.of(0, BATCH))) {
                reconcileOrder(id);
            }
            for (UUID id : orderRepo.findReconcilableIds(OrderStatus.PENDING_PAYMENT,
                    now.minus(Duration.ofDays(2)), now.minus(Duration.ofHours(1)),
                    now.minus(Duration.ofHours(2)), PageRequest.of(0, BATCH))) {
                reconcileOrder(id);
            }
            for (UUID id : hireRepo.findReconcilableIds(HireStatus.ACCEPTED, ExtraFeeStatus.UNPAID,
                    now.minus(Duration.ofDays(7)), now.minus(Duration.ofMinutes(10)), PageRequest.of(0, BATCH))) {
                reconcileHire(id);
            }
        } catch (RazorpayException e) {
            // 429/5xx/network: poora round chhod do, agle round mein dobara
            log.warn("Reconcile round beech mein roka (Razorpay error): {}", e.getMessage());
        }
    }

    private void reconcileOrder(UUID id) {
        PlanOrder o = orderRepo.findById(id).orElse(null);
        if (o == null || o.getRazorpayOrderId() == null) return;
        sync.reconcileRazorpayOrder(o.getRazorpayOrderId());
        orderRepo.touchReconciled(id, Instant.now());
    }

    private void reconcileHire(UUID id) {
        HireRequest h = hireRepo.findById(id).orElse(null);
        if (h == null || h.getRazorpayOrderId() == null) return;
        sync.reconcileRazorpayOrder(h.getRazorpayOrderId());
        hireRepo.touchReconciled(id, Instant.now());
    }

    // ------------------------------------------------------------------ expiry

    public void expireStale() {
        List<UUID> ids = orderRepo.findStaleIds(OrderStatus.PENDING_PAYMENT, Instant.now(), PageRequest.of(0, 50));
        for (UUID id : ids) {
            try {
                expireOne(id);
            } catch (RuntimeException e) {
                log.warn("Order {} expire nahi ho paya, agle round mein: {}", id, e.toString());
            }
        }
    }

    private void expireOne(UUID id) {
        PlanOrder o = orderRepo.findById(id).orElse(null);
        if (o == null) return;
        // Expire karne se pehle Razorpay se poochho ki kahin payment to nahi aa chuka.
        // Razorpay unreachable ho to expire mat karo (exception upar jaayegi, agle round mein try hoga).
        if (props.isEnabled() && o.getRazorpayOrderId() != null) {
            sync.reconcileRazorpayOrder(o.getRazorpayOrderId());
        }
        tx.executeWithoutResult(s -> {
            PlanOrder locked = orderRepo.findByIdForUpdate(id).orElse(null);
            if (locked == null || locked.getStatus() != OrderStatus.PENDING_PAYMENT) return;
            if (locked.getExpiresAt() == null || locked.getExpiresAt().isAfter(Instant.now())) return;
            if (payRepo.existsByOrderIdAndPurposeAndCapturePendingTrue(id, PaymentPurpose.PLAN)) return; // capture chal raha hai
            locked.setStatus(OrderStatus.EXPIRED);
            log.info("Order {} expire kiya", id);
        });
    }
}
