package com.setabite.backend.security.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.setabite.backend.common.cache.RedisSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class TokenBlacklistService {

    private static final String PREFIX = "jwt:revoked:";

    private final Cache<String, Boolean> revoked;
    private final Duration ttl;
    private final RedisSupport redis;

    // Token ki max life jitni hi entry rakhte hain, uske baad token waise bhi expire ho chuka hota hai
    public TokenBlacklistService(@Value("${app.jwt.expiration-ms}") long expirationMs, RedisSupport redis) {
        this.ttl = Duration.ofMillis(expirationMs);
        this.redis = redis;
        this.revoked = Caffeine.newBuilder()
                .expireAfterWrite(ttl)
                .maximumSize(500_000)
                .build();
    }

    public void revoke(String jti) {
        if (jti == null) return;
        revoked.put(jti, Boolean.TRUE);
        if (redis.available()) {
            try {
                redis.template().opsForValue().set(PREFIX + jti, "1", ttl);
            } catch (RuntimeException e) {
                redis.markFailure(e);
            }
        }
    }

    public boolean isRevoked(String jti) {
        if (jti == null) return false;
        if (revoked.getIfPresent(jti) != null) return true;
        if (redis.available()) {
            try {
                return Boolean.TRUE.equals(redis.template().hasKey(PREFIX + jti));
            } catch (RuntimeException e) {
                redis.markFailure(e);
            }
        }
        return false;
    }
}
