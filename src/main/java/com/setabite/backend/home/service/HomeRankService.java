package com.setabite.backend.home.service;

import com.setabite.backend.hiring.enums.HireStatus;
import com.setabite.backend.hiring.repository.HireRequestRepository;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.influencer.entity.InfluencerProfile;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.repository.ShopPhotoRepository;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.enums.VerificationStatus;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Homepage ranking score (0-100). Rule-based, har ghante chalta hai.
 * <p>
 * Influencer: completeness 30 + reach 25 + activity 25 + freshness 20
 * Shop:       photos 30 + board photo 10 + paid orders 30 + freshness 30
 * (Ratings aane par influencer formula mein "rating" ka hissa add hoga.)
 */
@Service
@RequiredArgsConstructor
public class HomeRankService {

    private static final Logger log = LoggerFactory.getLogger(HomeRankService.class);
    private static final int BATCH = 200;
    private static final Duration ACTIVITY_WINDOW = Duration.ofDays(90);
    private static final double FRESH_DAYS = 30.0;

    private final InfluencerProfileRepository influencerRepo;
    private final ShopkeeperProfileRepository shopRepo;
    private final HireRequestRepository hireRepo;
    private final PlanOrderRepository orderRepo;
    private final ShopPhotoRepository photoRepo;
    private final HomeService homeService;

    @Scheduled(cron = "0 5 * * * *")   // har ghante, 5 minute par
    public void recomputeAll() {
        try {
            Instant now = Instant.now();
            int inf = recomputeInfluencers(now);
            int shops = recomputeShops(now);
            homeService.evictAll();
            log.info("Home rank: {} influencer, {} shop score update hue", inf, shops);
        } catch (Exception e) {
            log.error("Home rank job fail hua", e);
        }
    }

    // ---------------- influencers ----------------
    int recomputeInfluencers(Instant now) {
        Map<UUID, Long> accepted = new HashMap<>();
        for (Object[] row : hireRepo.acceptedCountsSince(HireStatus.ACCEPTED, now.minus(ACTIVITY_WINDOW))) {
            accepted.put((UUID) row[0], (Long) row[1]);
        }
        int changed = 0;
        int page = 0;
        Page<InfluencerProfile> batch;
        do {
            batch = influencerRepo.findForRanking(VerificationStatus.VERIFIED, PageRequest.of(page++, BATCH));
            for (InfluencerProfile p : batch.getContent()) {
                double score = influencerScore(p, accepted.getOrDefault(p.getId(), 0L), now);
                if (Math.abs(score - p.getRankScore()) >= 0.01) {
                    influencerRepo.updateRankScore(p.getId(), score);
                    changed++;
                }
            }
        } while (batch.hasNext());
        return changed;
    }

    static double influencerScore(InfluencerProfile p, long acceptedRecently, Instant now) {
        double completeness = 0;
        if (p.getBio() != null && p.getBio().strip().length() >= 20) completeness += 8;
        if (notBlank(p.getInstagramUrl())) completeness += 6;
        if (notBlank(p.getYoutubeUrl())) completeness += 4;
        if (p.getFollowersCount() != null && p.getFollowersCount() > 0) completeness += 6;
        if (p.getFeePerVideo() != null) completeness += 6;

        // 1M followers = full 25. Log scale, taaki bade accounts hi sab kuch na le jaayein
        int followers = p.getFollowersCount() == null ? 0 : Math.max(p.getFollowersCount(), 0);
        double reach = Math.min(25.0, 25.0 * Math.log10(followers + 1.0) / 6.0);

        // har accepted hire (90 din) = 5 points, max 25
        double activity = Math.min(25.0, acceptedRecently * 5.0);

        return round(completeness + reach + activity + freshness(p.getVerifiedAt(), now, 20.0));
    }

    // ---------------- shops ----------------
    int recomputeShops(Instant now) {
        Map<UUID, Long> photos = new HashMap<>();
        for (Object[] row : photoRepo.photoCounts()) photos.put((UUID) row[0], (Long) row[1]);
        Set<UUID> withBoard = new HashSet<>(photoRepo.shopIdsWithBoardPhoto());
        Map<UUID, Long> paid = new HashMap<>();
        for (Object[] row : orderRepo.paidCountsSince(now.minus(ACTIVITY_WINDOW))) {
            paid.put((UUID) row[0], (Long) row[1]);
        }
        int changed = 0;
        int page = 0;
        Page<ShopkeeperProfile> batch;
        do {
            batch = shopRepo.findForRanking(VerificationStatus.VERIFIED, PageRequest.of(page++, BATCH));
            for (ShopkeeperProfile s : batch.getContent()) {
                double score = shopScore(s, photos.getOrDefault(s.getId(), 0L),
                        withBoard.contains(s.getId()), paid.getOrDefault(s.getId(), 0L), now);
                if (Math.abs(score - s.getRankScore()) >= 0.01) {
                    shopRepo.updateRankScore(s.getId(), score);
                    changed++;
                }
            }
        } while (batch.hasNext());
        return changed;
    }

    static double shopScore(ShopkeeperProfile s, long photoCount, boolean hasBoard, long paidRecently, Instant now) {
        double photos = Math.min(photoCount, 4) * 7.5;               // 4 photo = 30
        double board = hasBoard ? 10 : 0;
        double orders = Math.min(30.0, paidRecently * 15.0);          // 2 paid orders (90 din) = 30
        return round(photos + board + orders + freshness(s.getVerifiedAt(), now, 30.0));
    }

    // ---------------- helpers ----------------
    /** Naye verified profile ko 30 din tak boost, linearly ghatta hai (cold start) */
    static double freshness(Instant verifiedAt, Instant now, double max) {
        if (verifiedAt == null) return 0;
        double days = Duration.between(verifiedAt, now).toHours() / 24.0;
        if (days < 0) days = 0;
        return Math.max(0.0, max * (1.0 - days / FRESH_DAYS));
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
