package com.setabite.backend.common.util;

/** City free text hai: spacing aur case ka fark same-city matching na bigade */
public final class CityUtil {

    private CityUtil() {}

    public static String normalize(String city) {
        return city == null ? null : city.trim().replaceAll("\\s+", " ");
    }

    public static boolean same(String a, String b) {
        return a != null && b != null && normalize(a).equalsIgnoreCase(normalize(b));
    }
}
