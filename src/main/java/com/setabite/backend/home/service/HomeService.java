package com.setabite.backend.home.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.util.CityUtil;
import com.setabite.backend.common.util.PhotoUrls;
import com.setabite.backend.home.dto.HomeDtos.*;
import com.setabite.backend.influencer.entity.InfluencerProfile;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.enums.VerificationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Homepage data. Sections sirf city par depend karte hain (user par nahi),
 * isliye city ke hisaab se cache hote hain. 5 min TTL + rank job ke baad evict.
 */
@Service
@RequiredArgsConstructor
public class HomeService {

    private static final int SECTION_SIZE = 10;
    private static final Pageable TOP = PageRequest.of(0, SECTION_SIZE);
    private static final Pageable PUBLIC_TOP = PageRequest.of(0, 8);
    private static final VerificationStatus OK = VerificationStatus.VERIFIED;

    private final InfluencerProfileRepository influencerRepo;
    private final ShopkeeperProfileRepository shopRepo;

    private final Cache<String, ShopHomeResponse> shopCache = newCache();
    private final Cache<String, InfluencerHomeResponse> influencerCache = newCache();
    private final Cache<String, PublicHomeResponse> publicCache = newCache();

    private static <V> Cache<String, V> newCache() {
        // maximumSize: city keys user se aati hain, cache unbounded nahi badhna chahiye
        return Caffeine.newBuilder().maximumSize(500).expireAfterWrite(Duration.ofMinutes(5)).build();
    }

    public void evictAll() {
        shopCache.invalidateAll();
        influencerCache.invalidateAll();
        publicCache.invalidateAll();
    }

    // ---------------- shopkeeper home ----------------
    @Transactional(readOnly = true)
    public ShopHomeResponse forShopkeeper(UUID userId) {
        ShopkeeperProfile me = shopRepo.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop profile nahi mila"));
        String city = CityUtil.normalize(me.getCity());
        return shopCache.get(key(city), k -> new ShopHomeResponse(
                city,
                inf(influencerRepo.topInCity(OK, city, TOP), city),
                inf(influencerRepo.newInCity(OK, city, TOP), city),
                inf(influencerRepo.cheapInCity(OK, city, TOP), city),
                inf(influencerRepo.topOutsideCity(OK, city, TOP), city)));
    }

    // ---------------- influencer home ----------------
    @Transactional(readOnly = true)
    public InfluencerHomeResponse forInfluencer(UUID userId) {
        InfluencerProfile me = influencerRepo.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Influencer profile nahi mila"));
        String city = CityUtil.normalize(me.getCity());
        return influencerCache.get(key(city), k -> new InfluencerHomeResponse(
                city,
                shops(shopRepo.topInCity(OK, city, TOP), city),
                shops(shopRepo.newInCity(OK, city, TOP), city),
                shops(shopRepo.topOutsideCity(OK, city, TOP), city)));
    }

    // ---------------- public (bina login) ----------------
    @Transactional(readOnly = true)
    public PublicHomeResponse forPublic() {
        return publicCache.get("all", k -> new PublicHomeResponse(
                new PublicStats(influencerRepo.countByVerificationStatus(OK),
                        shopRepo.countByVerificationStatus(OK),
                        influencerRepo.findCities(OK).size()),
                influencerRepo.topAnywhere(OK, PUBLIC_TOP).stream()
                        .map(p -> new PublicInfluencerCard(p.getUser().getName(), p.getCity(), p.getFollowersCount(), PhotoUrls.influencer(p)))
                        .toList()));
    }

    // ---------------- mapping ----------------
    private static String key(String city) {
        return city == null ? "" : city.toLowerCase(Locale.ROOT);
    }

    private static List<InfluencerCard> inf(List<InfluencerProfile> list, String myCity) {
        return list.stream().map(p -> {
            boolean same = CityUtil.same(p.getCity(), myCity);
            return new InfluencerCard(p.getId(), p.getUser().getName(), p.getCity(), p.getBio(),
                    p.getInstagramUrl(), p.getYoutubeUrl(), p.getFollowersCount(), p.getFeePerVideo(),
                    same, !same, PhotoUrls.influencer(p));
        }).toList();
    }

    private static List<ShopCard> shops(List<ShopkeeperProfile> list, String myCity) {
        return list.stream()
                .map(s -> new ShopCard(s.getId(), s.getShopName(), s.getCity(), CityUtil.same(s.getCity(), myCity)))
                .toList();
    }
}
