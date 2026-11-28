package com.setabite.backend.ratelimit;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.setabite.backend.user.TooManyRequestsException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.ConsumptionProbe;
import org.springframework.stereotype.Service;
import com.github.benmanes.caffeine.cache.Cache;
import io.github.bucket4j.Bucket;

import java.time.Duration;

@Service
public class RateLimitService {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(2))
            .maximumSize(200_000)
            .build();

    public ConsumptionProbe tryConsume(RateLimitRule rule, String key) {
        Bucket bucket = buckets.get(rule.name() + ":" + key, k -> newBucket(rule));
        return bucket.tryConsumeAndReturnRemaining(1);
    }

    /** Limit cross hui to exception throw karta hai (controller/service level ke liye) */
    public void check(RateLimitRule rule, String key) {
        ConsumptionProbe probe = tryConsume(rule, key);
        if (!probe.isConsumed()) {
            throw new TooManyRequestsException(retryAfterSeconds(probe));
        }
    }

    public static long retryAfterSeconds(ConsumptionProbe probe) {
        long seconds = (long) Math.ceil(probe.getNanosToWaitForRefill() / 1_000_000_000.0);
        return Math.max(seconds, 1);
    }

    private Bucket newBucket(RateLimitRule rule) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(rule.capacity())
                .refillIntervally(rule.capacity(), rule.period())
                .build();
        return Bucket.builder().addLimit(limit).build();
    }
}
