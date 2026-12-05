package com.setabite.backend.security.service;

import com.setabite.backend.common.cache.RedisSupport;
import com.setabite.backend.security.entity.RevokedToken;
import com.setabite.backend.security.repository.RevokedTokenRepository;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/**
 * Logout kiye hue tokens. Source of truth DB (revoked_tokens) hai, isliye restart ke baad ya Redis ke bina bhi
 * token revoked rehta hai. Caffeine 30s ka cache hai (doosre servers par bhi max 30s mein asar), Redis ON ho to turant.
 */
@Service
public class TokenBlacklistService {

    private static final String PREFIX = "jwt:revoked:";

    private final RevokedTokenRepository repo;
    private final RedisSupport redis;
    private final Duration ttl;
    private final LoadingCache<String, Boolean> cache;

    public TokenBlacklistService(@Value("${app.jwt.expiration-ms}") long expirationMs,
                                 RevokedTokenRepository repo,
                                 RedisSupport redis) {
        this.repo = repo;
        this.redis = redis;
        this.ttl = Duration.ofMillis(expirationMs);
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(30))
                .maximumSize(200_000)
                .build(repo::existsById);
    }

    public void revoke(String jti, Instant tokenExpiresAt) {
        if (jti == null) return;
        Instant exp = tokenExpiresAt != null ? tokenExpiresAt : Instant.now().plus(ttl);
        if (!repo.existsById(jti)) {
            repo.save(new RevokedToken(jti, exp, Instant.now()));
        }
        cache.put(jti, Boolean.TRUE);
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
        if (redis.available()) {
            try {
                if (Boolean.TRUE.equals(redis.template().hasKey(PREFIX + jti))) return true;
            } catch (RuntimeException e) {
                redis.markFailure(e);
            }
        }
        return Boolean.TRUE.equals(cache.get(jti));
    }
}
