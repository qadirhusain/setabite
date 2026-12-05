package com.setabite.backend.common.util;

/** URL fields ke liye regex: sirf https, sahi domain, koi space ya javascript: nahi */
public final class UrlRules {

    private UrlRules() {}

    public static final String INSTAGRAM =
            "(?i)^$|^https://([a-z0-9-]+\\.)?instagram\\.com([/?#][^\\s]*)?$";
    public static final String INSTAGRAM_MSG = "Instagram URL https://instagram.com/... jaisa hona chahiye";

    public static final String YOUTUBE =
            "(?i)^$|^https://([a-z0-9-]+\\.)?(youtube\\.com|youtu\\.be)([/?#][^\\s]*)?$";
    public static final String YOUTUBE_MSG = "YouTube URL https://youtube.com/... jaisa hona chahiye";

    /** Maps link: koi bhi http(s) link, par space ya javascript:/data: jaisi scheme nahi */
    public static final String LINK = "(?i)^$|^https?://[^\\s]+$";
    public static final String LINK_MSG = "Link http:// ya https:// se shuru hona chahiye";
}
