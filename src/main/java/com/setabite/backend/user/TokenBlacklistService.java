package com.setabite.backend.user;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class TokenBlacklistService {

    private final Cache<String, Boolean> revoked;

    // Token ki max life jitni hi entry rakhte hain, uske baad token waise bhi expire ho chuka hota hai
    public TokenBlacklistService(@Value("${app.jwt.expiration-ms}") long expirationMs) {
        this.revoked = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMillis(expirationMs))
                .maximumSize(500_000)
                .build();
    }

    public void revoke(String jti) {
        revoked.put(jti, Boolean.TRUE);
    }

    public boolean isRevoked(String jti) {
        return jti != null && revoked.getIfPresent(jti) != null;
    }
}
