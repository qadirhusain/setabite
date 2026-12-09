package com.setabite.backend.hiring.service;

import com.setabite.backend.common.email.EmailService;
import com.setabite.backend.common.email.NotificationService;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.util.CityUtil;
import com.setabite.backend.common.util.PhotoUrls;
import com.setabite.backend.hiring.dto.HiringDtos.*;
import com.setabite.backend.hiring.entity.HireRequest;
import com.setabite.backend.hiring.entity.PlanOrder;
import com.setabite.backend.hiring.enums.ExtraFeeStatus;
import com.setabite.backend.hiring.enums.HireStatus;
import com.setabite.backend.hiring.enums.OrderStatus;
import com.setabite.backend.hiring.repository.HireRequestRepository;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.influencer.entity.InfluencerProfile;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.payment.util.Money;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.service.ShopVerificationService;
import com.setabite.backend.user.enums.VerificationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class HireService {

    private final HireRequestRepository hireRepo;
    private final PlanOrderRepository orderRepo;
    private final InfluencerProfileRepository influencerRepo;
    private final ShopVerificationService verificationService;
    private final EmailService emailService;
    private final NotificationService notifier;

    private record Terms(boolean sameCity, BigDecimal feePerVideo, BigDecimal extraFee) {}

    // ================= SHOPKEEPER =================
    @Transactional
    public HireView create(UUID userId, UUID orderId, CreateHireRequest req) {
        verificationService.requireVerified(userId);

        // Order row lock: quota check do requests ek saath cross na kar sakein
        PlanOrder order = orderRepo.findByIdForUpdate(orderId)
                .filter(o -> o.getShop().getUser().getId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order nahi mila"));
        if (order.getStatus() != OrderStatus.ACTIVE) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Order abhi active nahi hai. Payment confirm hone ke baad hi hire kar sakte hain");
        }

        InfluencerProfile inf = influencerRepo.findById(req.influencerProfileId())
                .filter(p -> p.getVerificationStatus() == VerificationStatus.VERIFIED
                        && p.getUser().isEnabled())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Influencer nahi mila"));

        int count = req.videoCount();
        long remaining = order.getInfluencerVideos()
                - hireRepo.videosUsed(order.getId(), HireStatus.COUNTED);
        if (count > remaining) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Is order mein sirf " + Math.max(remaining, 0) + " video baaki hain");
        }
        if (hireRepo.countActive(order.getId(), inf.getId(), HireStatus.COUNTED) > 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Is influencer ko is order mein pehle se request bhej chuke ho");
        }

        Terms t = termsFor(order.getShop(), inf, count);
        HireRequest h = new HireRequest();
        h.setOrder(order);
        h.setInfluencer(inf);
        h.setVideoCount(count);
        h.setSameCity(t.sameCity());
        h.setFeePerVideo(t.feePerVideo());
        h.setExtraFee(t.extraFee());
        h.setExtraFeePaise(Money.toPaise(t.extraFee()));
        hireRepo.save(h);

        String infEmail = inf.getUser().getEmail(), infName = inf.getUser().getName();
        String shopName = order.getShop().getShopName();
        notifier.afterCommit(() -> emailService.sendHireRequested(infEmail, infName, shopName, null));
        return toView(h);
    }

    @Transactional(readOnly = true)
    public List<HireView> forOrder(UUID userId, UUID orderId) {
        PlanOrder order = orderRepo.findById(orderId)
                .filter(o -> o.getShop().getUser().getId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order nahi mila"));
        return hireRepo.findByOrder(order.getId()).stream().map(this::toView).toList();
    }

    @Transactional
    public HireView cancel(UUID userId, UUID hireId) {
        HireRequest h = hireRepo.findByIdForUpdate(hireId)
                .filter(x -> x.getOrder().getShop().getUser().getId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Request nahi mili"));
        boolean acceptedUnpaid = h.getStatus() == HireStatus.ACCEPTED
                && h.getExtraFeeStatus() == ExtraFeeStatus.UNPAID;
        if (!acceptedUnpaid) {
            // Accepted + extra fee PAID wali request user khud cancel nahi kar sakta (refund admin se)
            requireRequested(h);
        }
        h.setStatus(HireStatus.CANCELLED);
        h.setDecidedAt(Instant.now());
        if (acceptedUnpaid) {
            // Razorpay order khula ho to bhi: baad mein aaya payment LATE maan kar auto-refund hoga
            h.setExtraFeeStatus(ExtraFeeStatus.NONE);
        }
        return toView(h);
    }

    // ================= INFLUENCER =================
    @Transactional(readOnly = true)
    public List<InfluencerHireView> incoming(UUID userId) {
        return hireRepo.findIncoming(userId).stream().map(this::toInfluencerView).toList();
    }

    @Transactional
    public InfluencerHireView accept(UUID userId, UUID hireId) {
        HireRequest h = ownForUpdate(userId, hireId);
        requireRequested(h);

        InfluencerProfile inf = h.getInfluencer();
        if (inf.getVerificationStatus() != VerificationStatus.VERIFIED) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Profile verify hone ke baad hi request accept kar sakte ho");
        }
        // Request ke baad city/fee badli ho to purani terms par accept nahi
        Terms t = termsFor(h.getOrder().getShop(), inf, h.getVideoCount());
        if (t.sameCity() != h.isSameCity() || t.extraFee().compareTo(h.getExtraFee()) != 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "City ya fee badal gayi hai. Shopkeeper ko naya request bhejna padega");
        }
        h.setStatus(HireStatus.ACCEPTED);
        h.setDecidedAt(Instant.now());
        if (h.getExtraFeePaise() > 0) {
            h.setExtraFeeStatus(ExtraFeeStatus.UNPAID);
        }
        notifyShop(h, true);
        return toInfluencerView(h);
    }

    @Transactional
    public InfluencerHireView reject(UUID userId, UUID hireId, String reason) {
        HireRequest h = ownForUpdate(userId, hireId);
        requireRequested(h);
        h.setStatus(HireStatus.REJECTED);
        h.setDecisionReason(reason.trim());
        h.setDecidedAt(Instant.now());
        notifyShop(h, false);
        return toInfluencerView(h);
    }

    // ================= helpers =================
    private void notifyShop(HireRequest h, boolean accepted) {
        var owner = h.getOrder().getShop().getUser();
        String to = owner.getEmail();
        String shopName = h.getOrder().getShop().getShopName();
        String infName = h.getInfluencer().getUser().getName();
        notifier.afterCommit(() -> emailService.sendHireDecision(to, shopName, infName, accepted));
    }

    private HireRequest ownForUpdate(UUID userId, UUID hireId) {
        return hireRepo.findByIdForUpdate(hireId)
                .filter(x -> x.getInfluencer().getUser().getId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Request nahi mili"));
    }

    private void requireRequested(HireRequest h) {
        if (h.getStatus() != HireStatus.REQUESTED) {
            throw new ApiException(HttpStatus.CONFLICT, "Ye request pehle hi " + h.getStatus() + " ho chuki hai");
        }
    }

    // Same city: plan mein included (extra 0). Doosri city: feePerVideo x videos extra.
    private Terms termsFor(ShopkeeperProfile shop, InfluencerProfile inf, int videoCount) {
        if (CityUtil.same(shop.getCity(), inf.getCity())) {
            return new Terms(true, inf.getFeePerVideo(), BigDecimal.ZERO);
        }
        if (inf.getFeePerVideo() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Is influencer ne apni fee set nahi ki");
        }
        return new Terms(false, inf.getFeePerVideo(),
                inf.getFeePerVideo().multiply(BigDecimal.valueOf(videoCount)));
    }

    private HireView toView(HireRequest h) {
        InfluencerProfile i = h.getInfluencer();
        return new HireView(h.getId(), h.getOrder().getId(), i.getId(), i.getUser().getName(),
                i.getCity(), h.getVideoCount(), h.isSameCity(), h.getExtraFee(), h.getStatus(),
                h.getDecisionReason(), h.getCreatedAt(), h.getDecidedAt(), h.getExtraFeeStatus(), PhotoUrls.influencer(i));
    }

    private InfluencerHireView toInfluencerView(HireRequest h) {
        ShopkeeperProfile s = h.getOrder().getShop();
        return new InfluencerHireView(h.getId(), h.getOrder().getId(), s.getShopName(), s.getCity(),
                h.getVideoCount(), h.isSameCity(), h.getExtraFee(), h.getStatus(),
                h.getDecisionReason(), h.getCreatedAt(), h.getDecidedAt(), h.getExtraFeeStatus());
    }

    // ================= ADMIN =================
    @Transactional(readOnly = true)
    public Page<AdminHireView> adminList(HireStatus status, Pageable pageable) {
        return hireRepo.findByStatus(status, pageable).map(h -> {
            ShopkeeperProfile s = h.getOrder().getShop();
            InfluencerProfile i = h.getInfluencer();
            return new AdminHireView(h.getId(), h.getOrder().getId(), s.getShopName(), s.getCity(),
                    i.getId(), i.getUser().getName(), i.getCity(), h.getVideoCount(), h.isSameCity(),
                    h.getExtraFee(), h.getStatus(), h.getDecisionReason(),
                    h.getCreatedAt(), h.getDecidedAt(), h.getExtraFeeStatus(), i.getPhotoKey() != null);
        });
    }
}