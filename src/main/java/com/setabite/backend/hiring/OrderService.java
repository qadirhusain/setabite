package com.setabite.backend.hiring;

import com.setabite.backend.hiring.HiringDtos.*;
import com.setabite.backend.shopkeeper.ShopVerificationService;
import com.setabite.backend.shopkeeper.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.ShopkeeperProfileRepository;
import com.setabite.backend.user.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final PlanOrderRepository orderRepo;
    private final PlanRepository planRepo;
    private final ShopkeeperProfileRepository shopRepo;
    private final HireRequestRepository hireRepo;
    private final ShopVerificationService verificationService;

    // ---------- shopkeeper ----------
    @Transactional
    public OrderView create(UUID userId, UUID planId) {
        verificationService.requireVerified(userId);
        ShopkeeperProfile shop = shopRepo.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop profile nahi mila"));
        Plan plan = planRepo.findById(planId).filter(Plan::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Plan nahi mila"));

        PlanOrder o = new PlanOrder();
        o.setShop(shop);
        o.setPlan(plan);
        o.setPlanName(plan.getName());
        o.setPlanPrice(plan.getPrice());
        o.setInfluencerVideos(plan.getInfluencerVideos());
        orderRepo.save(o);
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
        o.setStatus(OrderStatus.CANCELLED);
        return toView(o);
    }

    // ---------- admin ----------
    @Transactional(readOnly = true)
    public Page<AdminOrderView> list(OrderStatus status, Pageable pageable) {
        return orderRepo.findByStatus(status, pageable).map(this::toAdminView);
    }

    // Razorpay aane tak admin manually payment confirm karta hai
    @Transactional
    public AdminOrderView confirmPayment(UUID orderId, UUID adminId) {
        PlanOrder o = orderRepo.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order nahi mila"));
        if (o.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ApiException(HttpStatus.CONFLICT, "Order payment pending nahi hai");
        }
        o.setStatus(OrderStatus.ACTIVE);
        o.setPaidAt(Instant.now());
        o.setConfirmedBy(adminId);
        return toAdminView(o);
    }

    // ---------- views ----------
    private long used(PlanOrder o) {
        return hireRepo.videosUsed(o.getId(), HireStatus.COUNTED);
    }

    private OrderView toView(PlanOrder o) {
        return new OrderView(o.getId(), o.getPlan().getId(), o.getPlanName(), o.getPlanPrice(),
                o.getInfluencerVideos(), used(o), o.getStatus(), o.getPaidAt(), o.getCreatedAt());
    }

    private AdminOrderView toAdminView(PlanOrder o) {
        ShopkeeperProfile s = o.getShop();
        return new AdminOrderView(o.getId(), s.getShopName(), s.getCity(), s.getUser().getName(),
                s.getUser().getEmail(), o.getPlanName(), o.getPlanPrice(), o.getInfluencerVideos(),
                used(o), o.getStatus(), o.getPaidAt(), o.getCreatedAt());
    }
}