package com.setabite.backend.user.service;

import com.setabite.backend.common.cache.RedisSupport;
import com.setabite.backend.user.entity.User;
import com.setabite.backend.user.repository.UserRepository;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

// Har request par "user enabled hai ya nahi" check.
// Redis ON: shared cache (saare servers par disable turant). Redis OFF/down: Caffeine ya seedha DB.
@Service
public class UserStatusService {

    private static final String PREFIX = "user:enabled:";
    private static final Duration REDIS_TTL = Duration.ofMinutes(5);

    private final UserRepository userRepo;
    private final RedisSupport redis;
    private final LoadingCache<UUID, Boolean> local;
    // password badalne ka time (epoch seconds, 0 = kabhi nahi). Isse purane JWT reject hote hain.
    private final LoadingCache<UUID, Long> passwordChanged;

    public UserStatusService(UserRepository userRepo, RedisSupport redis) {
        this.userRepo = userRepo;
        this.redis = redis;
        this.local = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(30))
                .maximumSize(100_000)
                .build(this::loadFromDb);
        this.passwordChanged = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(30))
                .maximumSize(100_000)
                .build(id -> userRepo.findPasswordChangedAt(id).map(Instant::getEpochSecond).orElse(0L));
    }

    /** Token password badalne ke baad bana hai? (iat seconds mein; same second wale naye token bhi chalte hain) */
    public boolean isTokenFresh(UUID userId, long issuedAtEpochSeconds) {
        Long changed = passwordChanged.get(userId);
        return changed == null || changed == 0L || issuedAtEpochSeconds >= changed;
    }

    /** Password reset commit hone ke baad is server ka cache saaf (baaki servers par max 30s mein) */
    public void evictAfterCommit(UUID userId) {
        Runnable r = () -> passwordChanged.invalidate(userId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    r.run();
                }
            });
        } else {
            r.run();
        }
    }

    public boolean isEnabled(UUID userId) {
        if (!redis.available()) {
            return Boolean.TRUE.equals(local.get(userId));
        }

        String cached = null;
        boolean redisOk = true;
        try {
            cached = redis.template().opsForValue().get(PREFIX + userId);
        } catch (RuntimeException e) {
            redis.markFailure(e);
            redisOk = false;
        }
        if (cached != null) return "1".equals(cached);

        boolean enabled = loadFromDb(userId);
        if (redisOk) {
            try {
                // setIfAbsent: admin ne beech mein naya value likh diya ho to purani value uske upar na chadhe
                redis.template().opsForValue().setIfAbsent(PREFIX + userId, enabled ? "1" : "0", REDIS_TTL);
            } catch (RuntimeException e) {
                redis.markFailure(e);
            }
        }
        return enabled;
    }

    // Admin disable/enable ke baad: transaction commit hone ke BAAD naya value publish karo
    public void setAfterCommit(UUID userId, boolean enabled) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish(userId, enabled);
                }
            });
        } else {
            publish(userId, enabled);
        }
    }

    private void publish(UUID userId, boolean enabled) {
        local.invalidate(userId);
        if (redis.available()) {
            try {
                redis.template().opsForValue().set(PREFIX + userId, enabled ? "1" : "0", REDIS_TTL);
            } catch (RuntimeException e) {
                redis.markFailure(e);
            }
        }
    }

    private boolean loadFromDb(UUID id) {
        return userRepo.findById(id).map(User::isEnabled).orElse(false);
    }
}