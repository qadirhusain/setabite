package com.setabite.backend.influencer.repository;

import com.setabite.backend.influencer.entity.InfluencerProfile;
import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface InfluencerProfileRepository extends JpaRepository<InfluencerProfile, UUID> {

    Optional<InfluencerProfile> findByUserId(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from InfluencerProfile p where p.user.id = :userId")
    Optional<InfluencerProfile> findByUserIdForUpdate(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from InfluencerProfile p where p.id = :id")
    Optional<InfluencerProfile> findByIdForUpdate(UUID id);

    Page<InfluencerProfile> findByVerificationStatus(VerificationStatus status, Pageable pageable);

    // Public listing: sirf VERIFIED + same city
    Page<InfluencerProfile> findByVerificationStatusAndCityIgnoreCase(
            VerificationStatus status, String city, Pageable pageable);

    @Query("select p from InfluencerProfile p where p.verificationStatus = :status " +
            "and lower(p.city) = lower(:city) and p.user.enabled = true")
    Page<InfluencerProfile> findListable(VerificationStatus status, String city, Pageable pageable);

    long countByVerificationStatus(VerificationStatus status);
}
