package com.setabite.backend.user;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.UUID;

// Har request par "user enabled hai ya nahi" check. Cache sirf DB ka load kam karne ke liye.
@Service
public class UserStatusService {

    private final LoadingCache<UUID, Boolean> cache;

    public UserStatusService(UserRepository userRepo) {
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(30))
                .maximumSize(100_000)
                .build(id -> userRepo.findById(id).map(User::isEnabled).orElse(false));
    }

    public boolean isEnabled(UUID userId) {
        return Boolean.TRUE.equals(cache.get(userId));
    }

    // Transaction commit hone ke baad hi cache saaf karo, warna purani value wapas load ho sakti hai
    public void evictAfterCommit(UUID userId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cache.invalidate(userId);
                }
            });
        } else {
            cache.invalidate(userId);
        }
    }
}