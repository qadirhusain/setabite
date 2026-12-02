package com.setabite.backend.ratelimit.model;

public record RateLimitResult(boolean allowed, long retryAfterSeconds) {

    public static RateLimitResult ok() {
        return new RateLimitResult(true, 0);
    }

    public static RateLimitResult blocked(long retryAfterSeconds) {
        return new RateLimitResult(false, Math.max(retryAfterSeconds, 1));
    }
}