package com.setabite.backend.hiring.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.hiring.dto.HiringDtos.*;
import com.setabite.backend.hiring.entity.Plan;
import com.setabite.backend.hiring.entity.PlanOrder;
import com.setabite.backend.hiring.enums.HireStatus;
import com.setabite.backend.hiring.enums.OrderStatus;
import com.setabite.backend.hiring.repository.HireRequestRepository;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.hiring.repository.PlanRepository;
import com.setabite.backend.payment.enums.PaymentMethod;
import com.setabite.backend.payment.enums.PaymentPurpose;
import com.setabite.backend.payment.razorpay.RazorpayProps;
import com.setabite.backend.payment.repository.PaymentRepository;
import com.setabite.backend.payment.util.Money;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.shopkeeper.service.ShopVerificationService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class OrderService {

    private final PlanOrderRepository orderRepo;
    private final PlanRepository planRepo;
    private final ShopkeeperProfileRepository shopRepo;
    private final HireRequestRepository hireRepo;
    private final ShopVerificationService verificationService;
    private final PaymentRepository payRepo;
    private final RazorpayProps props;
    private final TransactionTemplate tx;

    public OrderService(PlanOrderRepository orderRepo, PlanRepository planRepo,
                        ShopkeeperProfileRepository shopRepo, HireRequestRepository hireRepo,
                        ShopVerificationService verificationService, PaymentRepository payRepo,
                        RazorpayProps props, PlatformTransactionManager ptm) {
        this.orderRepo = orderRepo;
        this.planRepo = planRepo;
        this.shopRepo = shopRepo;
        this.hireRepo = hireRepo;
        this.verificationService = verificationService;
        this.payRepo = payRepo;
        this.props = props;
        this.tx = new TransactionTemplate(ptm);
    }

    // ---------- shopkeeper ----------

    /**
     * Ek shop + plan ka ek hi PENDING order ek samay par (DB unique index se bhi guarantee).
     * Double-click / do tabs: dono ko wahi order milta hai, naya nahi banta.
     */
    public OrderView create(UUID userId, UUID planId) {
        try {
            return tx.execute(s -> createTx(userId, planId));
        } catch (DataIntegrityViolationException race) {
            // Do requests ek saath aayin, doosri unique index se takraayi: ab pehla order mil jayega
            return tx.execute(s -> createTx(userId, planId));
        }
    }

    private OrderView createTx(UUID userId, UUID planId) {
        verificationService.requireVerified(userId);
        // Shop row lock: do requests ek saath free plan na le sakein
        ShopkeeperProfile shop = shopRepo.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop profile nahi mila"));
        Plan plan = planRepo.findById(planId).filter(Plan::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Plan nahi mila"));

        long amountPaise = Money.toPaise(plan.getPrice());
        if (amountPaise > 0 && amountPaise < Money.MIN_PAISE) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Is plan ka amount Rs. 1 se kam hai, online payment nahi ho sakta");
        }

        if (amountPaise == 0 && orderRepo.hasFreeOrder(shop.getId(), plan.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "Ye free plan aap pehle hi le chuke hain");
        }

        Instant now = Instant.now();
        for (PlanOrder old : orderRepo.findByShopAndPlanAndStatus(shop.getId(), plan.getId(), OrderStatus.PENDING_PAYMENT)) {
            if (old.getExpiresAt() == null || old.getExpiresAt().isAfter(now)) {
                return toView(old); // wahi open order dobara do
            }
            // Expire ho chuka lekin job ne abhi tak band nahi kiya: ab band karo (late payment refund ho jayega)
            old.setStatus(OrderStatus.EXPIRED);
            orderRepo.saveAndFlush(old);
        }

        PlanOrder o = new PlanOrder();
        o.setShop(shop);
        o.setPlan(plan);
        o.setPlanName(plan.getName());
        o.setPlanPrice(plan.getPrice());
        o.setAmountPaise(amountPaise);
        o.setInfluencerVideos(plan.getInfluencerVideos());
        if (amountPaise == 0) {
            o.setStatus(OrderStatus.ACTIVE);
            o.setPaymentMethod(PaymentMethod.FREE);
            o.setPaidAt(now);
        } else {
            o.setStatus(OrderStatus.PENDING_PAYMENT);
            o.setExpiresAt(now.plus(Duration.ofHours(props.getOrderExpiryHours())));
        }
        orderRepo.saveAndFlush(o);
        return toView(o);
    }

    @Transactional(readOnly = true)
    public List<OrderView> mine(UUID userId) {
        return orderRepo.findMine(userId).stream().map(this::toView).toList();
    }

    @Transactional
    public OrderView cancel(UUID userId, UUID orderId) {
        PlanOrder o = orderRepo.findByIdForUpdate(orderId)
                .filter(x -> x.getShop().getUser().getId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order nahi mila"));
        if (o.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ApiException(HttpStatus.CONFLICT, "Sirf payment pending order cancel ho sakta hai");
        }
        if (payRepo.existsByOrderIdAndPurposeAndCapturePendingTrue(o.getId(), PaymentPurpose.PLAN)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Aapka payment process ho raha hai. Kuch der baad dekhein, cancel abhi nahi ho sakta");
        }
        // Cancel ke baad koi payment aa jaye to wo LATE maana jayega aur auto-refund hoga
        o.setStatus(OrderStatus.CANCELLED);
        return toView(o);
    }

    // ---------- admin ----------
    @Transactional(readOnly = true)
    public Page<AdminOrderView> list(OrderStatus status, Pageable pageable) {
        return orderRepo.findByStatus(status, pageable).map(this::toAdminView);
    }

    /**
     * Admin manual confirm (offline payment / Razorpay band hone par). Iske baad us order par Razorpay payment
     * aaye to wo DUPLICATE maan kar auto-refund hota hai.
     */
    @Transactional
    public AdminOrderView confirmPayment(UUID orderId, UUID adminId, ConfirmPaymentRequest req) {
        PlanOrder o = orderRepo.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order nahi mila"));
        if (o.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ApiException(HttpStatus.CONFLICT, "Order payment pending nahi hai");
        }
        if (payRepo.existsByOrderIdAndPurposeAndCapturePendingTrue(o.getId(), PaymentPurpose.PLAN)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Is order ka Razorpay payment process ho raha hai. Kuch der baad dekhein");
        }
        if (req.amountPaise() != o.getAmountPaise()) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Amount order ke amount (" + o.getAmountPaise() + " paise) se match nahi karta");
        }
        o.setStatus(OrderStatus.ACTIVE);
        o.setPaidAt(Instant.now());
        o.setPaymentMethod(PaymentMethod.MANUAL);
        o.setConfirmedBy(adminId);
        o.setManualReference(req.reference().trim());
        o.setManualAmountPaise(req.amountPaise());
        o.setManualNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());
        return toAdminView(o);
    }

    // ---------- views ----------
    private long used(PlanOrder o) {
        return hireRepo.videosUsed(o.getId(), HireStatus.COUNTED);
    }

    private OrderView toView(PlanOrder o) {
        return new OrderView(o.getId(), o.getPlan().getId(), o.getPlanName(), o.getPlanPrice(),
                o.getInfluencerVideos(), used(o), o.getStatus(), o.getPaidAt(), o.getCreatedAt(),
                o.getPaymentMethod(), o.getExpiresAt());
    }

    private AdminOrderView toAdminView(PlanOrder o) {
        ShopkeeperProfile s = o.getShop();
        return new AdminOrderView(o.getId(), s.getShopName(), s.getCity(), s.getUser().getName(),
                s.getUser().getEmail(), o.getPlanName(), o.getPlanPrice(), o.getInfluencerVideos(),
                used(o), o.getStatus(), o.getPaidAt(), o.getCreatedAt(),
                o.getPaymentMethod(), o.getExpiresAt());
    }
}
