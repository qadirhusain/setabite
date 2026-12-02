package com.setabite.backend.admin.service;

import com.setabite.backend.hiring.enums.HireStatus;
import com.setabite.backend.hiring.enums.OrderStatus;
import com.setabite.backend.hiring.repository.HireRequestRepository;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.enums.Role;
import com.setabite.backend.user.enums.VerificationStatus;
import com.setabite.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdminStatsService {

    private final UserRepository userRepo;
    private final InfluencerProfileRepository influencerRepo;
    private final ShopkeeperProfileRepository shopRepo;
    private final PlanOrderRepository orderRepo;
    private final HireRequestRepository hireRepo;

    public record StatsView(
            Map<Role, Long> usersByRole,
            long disabledUsers,
            Map<VerificationStatus, Long> influencersByStatus,
            Map<VerificationStatus, Long> shopsByStatus,
            long shopsAwaitingReview,
            Map<OrderStatus, Long> ordersByStatus,
            Map<HireStatus, Long> hiresByStatus) {}

    @Transactional(readOnly = true)
    public StatsView stats() {
        Map<Role, Long> users = new EnumMap<>(Role.class);
        for (Role r : Role.values()) users.put(r, userRepo.countByRole(r));

        Map<VerificationStatus, Long> influencers = new EnumMap<>(VerificationStatus.class);
        Map<VerificationStatus, Long> shops = new EnumMap<>(VerificationStatus.class);
        for (VerificationStatus s : VerificationStatus.values()) {
            influencers.put(s, influencerRepo.countByVerificationStatus(s));
            shops.put(s, shopRepo.countByVerificationStatus(s));
        }

        Map<OrderStatus, Long> orders = new EnumMap<>(OrderStatus.class);
        for (OrderStatus s : OrderStatus.values()) orders.put(s, orderRepo.countByStatus(s));

        Map<HireStatus, Long> hires = new EnumMap<>(HireStatus.class);
        for (HireStatus s : HireStatus.values()) hires.put(s, hireRepo.countByStatus(s));

        return new StatsView(users, userRepo.countByEnabled(false), influencers, shops,
                shopRepo.countByVerificationStatusAndSubmittedAtIsNotNull(VerificationStatus.PENDING),
                orders, hires);
    }
}