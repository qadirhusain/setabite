package com.setabite.backend.ratelimit.service;

import com.setabite.backend.common.cache.RedisSupport;
import com.setabite.backend.common.exception.TooManyRequestsException;
import com.setabite.backend.ratelimit.model.RateLimitResult;
import com.setabite.backend.ratelimit.model.RateLimitRule;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

@Service
public class RateLimitService {

    // Fixed window: pehli request par window shuru, expiry par counter khatam.
    // INCR + PEXPIRE ek script mein, taaki beech mein crash hone par key bina expiry ke na rahe.
    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> WINDOW_SCRIPT = new DefaultRedisScript<>("""
            local c = redis.call('INCR', KEYS[1])
            local ttl = redis.call('PTTL', KEYS[1])
            if c == 1 or ttl < 0 then
              redis.call('PEXPIRE', KEYS[1], ARGV[1])
              ttl = tonumber(ARGV[1])
            end
            return {c, ttl}
            """, List.class);

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(2))
            .maximumSize(200_000)
            .build();

    private final RedisSupport redis;

    public RateLimitService(RedisSupport redis) {
        this.redis = redis;
    }

    public RateLimitResult tryConsume(RateLimitRule rule, String key) {
        if (redis.available()) {
            try {
                return consumeRedis(rule, key);
            } catch (RuntimeException e) {
                redis.markFailure(e);
            }
        }
        return consumeLocal(rule, key);
    }

    /**
     * Counter badhaye bina dekho ki limit already khatam to nahi (login mein sirf FAIL par ginti ke liye).
     * Redis mein key ka count padhta hai, local mein bucket ke bache tokens.
     */
    public boolean isExhausted(RateLimitRule rule, String key) {
        if (redis.available()) {
            try {
                Object v = redis.template().opsForValue().get("rl:" + rule.name() + ":" + key);
                return v != null && Long.parseLong(v.toString()) >= rule.capacity();
            } catch (RuntimeException e) {
                redis.markFailure(e);
            }
        }
        Bucket b = buckets.getIfPresent(rule.name() + ":" + key);
        return b != null && b.getAvailableTokens() <= 0;
    }

    /** Limit cross hui to exception throw karta hai (controller/service level ke liye) */
    public void check(RateLimitRule rule, String key) {
        RateLimitResult r = tryConsume(rule, key);
        if (!r.allowed()) {
            throw new TooManyRequestsException(r.retryAfterSeconds());
        }
    }

    // ---------- Redis ----------
    private RateLimitResult consumeRedis(RateLimitRule rule, String key) {
        List<?> res = redis.template().execute(
                WINDOW_SCRIPT,
                List.of("rl:" + rule.name() + ":" + key),
                String.valueOf(rule.period().toMillis()));
        if (res == null || res.size() < 2) {
            throw new IllegalStateException("Rate limit script ne khaali result diya");
        }
        long count = ((Number) res.get(0)).longValue();
        long ttlMs = ((Number) res.get(1)).longValue();

        if (count <= rule.capacity()) return RateLimitResult.ok();
        return RateLimitResult.blocked((long) Math.ceil(ttlMs / 1000.0));
    }

    // ---------- in-memory (Redis off ya down) ----------
    private RateLimitResult consumeLocal(RateLimitRule rule, String key) {
        Bucket bucket = buckets.get(rule.name() + ":" + key, k -> newBucket(rule));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) return RateLimitResult.ok();
        return RateLimitResult.blocked((long) Math.ceil(probe.getNanosToWaitForRefill() / 1_000_000_000.0));
    }

    private Bucket newBucket(RateLimitRule rule) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(rule.capacity())
                .refillIntervally(rule.capacity(), rule.period())
                .build();
        return Bucket.builder().addLimit(limit).build();
    }
}