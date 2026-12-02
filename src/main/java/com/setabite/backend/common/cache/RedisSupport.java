package com.setabite.backend.common.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RedisSupport {

    private static final Logger log = LoggerFactory.getLogger(RedisSupport.class);
    private static final long COOLDOWN_MS = 10_000;

    private final StringRedisTemplate template;
    private volatile long downUntilMillis = 0;

    public RedisSupport(@Value("${app.redis.enabled:false}") boolean enabled,
                        ObjectProvider<StringRedisTemplate> provider) {
        this.template = enabled ? provider.getIfAvailable() : null;
        log.info("Redis caching: {}", this.template != null ? "ON" : "OFF (in-memory)");
    }

    /** Redis configured hai aur abhi cooldown mein nahi hai */
    public boolean available() {
        return template != null && System.currentTimeMillis() >= downUntilMillis;
    }

    public StringRedisTemplate template() {
        return template;
    }

    /** Ek failure ke baad 10 second Redis skip, taaki har request timeout par na atke */
    public void markFailure(RuntimeException e) {
        downUntilMillis = System.currentTimeMillis() + COOLDOWN_MS;
        log.warn("Redis fail hua, {} second ke liye in-memory fallback: {}",
                COOLDOWN_MS / 1000, e.toString());
    }
}
