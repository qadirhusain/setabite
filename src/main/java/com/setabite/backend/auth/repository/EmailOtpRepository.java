package com.setabite.backend.auth.repository;

import com.setabite.backend.auth.entity.EmailOtp;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmailOtpRepository extends JpaRepository<EmailOtp, UUID> {

    /** Abhi tak use na hue OTP, naya pehle */
    @Query("select o from EmailOtp o where o.user.id = :userId and o.used = false order by o.createdAt desc")
    List<EmailOtp> findActiveForUser(UUID userId);

    @Query("select max(o.createdAt) from EmailOtp o where o.user.id = :userId")
    Optional<Instant> latestCreatedAt(UUID userId);

    @Modifying
    @Query("update EmailOtp o set o.used = true where o.user.id = :userId and o.used = false")
    void invalidateAllForUser(UUID userId);

    @Modifying
    @Query("delete from EmailOtp o where o.user.id = :userId")
    void deleteAllForUser(UUID userId);

    @Modifying
    @Query("delete from EmailOtp o where o.expiresAt < :before")
    int deleteExpired(Instant before);
}
