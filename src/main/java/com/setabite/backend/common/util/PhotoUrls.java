package com.setabite.backend.common.util;

import com.setabite.backend.influencer.entity.InfluencerProfile;

public final class PhotoUrls {
    private PhotoUrls() {}

    /** Public photo URL (sirf VERIFIED influencer ki serve hoti hai). ?v= se browser cache photo badalne par refresh hota hai */
    public static String influencer(InfluencerProfile p) {
        if (p.getPhotoKey() == null) return null;
        long v = p.getPhotoUpdatedAt() == null ? 0 : p.getPhotoUpdatedAt().toEpochMilli();
        return "/api/public/influencers/" + p.getId() + "/photo?v=" + v;
    }
}