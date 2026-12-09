package com.setabite.backend.home.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class HomeDtos {

    private HomeDtos() {}

    /** Shopkeeper ko dikhne wala influencer card. extraFeeApplies = doosri city ka extra fee lagega */
    public record InfluencerCard(UUID profileId, String name, String city, String bio,
                                 String instagramUrl, String youtubeUrl,
                                 Integer followersCount, BigDecimal feePerVideo,
                                 boolean sameCity, boolean extraFeeApplies, String photoUrl) {}

    public record ShopHomeResponse(String city,
                                   List<InfluencerCard> topInYourCity,
                                   List<InfluencerCard> newInYourCity,
                                   List<InfluencerCard> budgetFriendly,
                                   List<InfluencerCard> otherCities) {}

    /** Influencer ko dikhne wala shop card (address / maps / documents kabhi nahi) */
    public record ShopCard(UUID shopId, String shopName, String city, boolean sameCity) {}

    public record InfluencerHomeResponse(String city,
                                         List<ShopCard> shopsInYourCity,
                                         List<ShopCard> newShops,
                                         List<ShopCard> otherCities) {}

    /** Bina login: sirf minimal info, koi fee / link / bio nahi */
    public record PublicInfluencerCard(String name, String city, Integer followersCount, String photoUrl) {}

    public record PublicStats(long verifiedInfluencers, long verifiedShops, long cities) {}

    public record PublicHomeResponse(PublicStats stats, List<PublicInfluencerCard> featured) {}
}
