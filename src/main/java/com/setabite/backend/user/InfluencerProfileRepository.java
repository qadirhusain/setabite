package com.setabite.backend.user;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface InfluencerProfileRepository extends JpaRepository<InfluencerProfile, UUID> {

    Optional<InfluencerProfile> findByUserId(UUID userId);

    Page<InfluencerProfile> findByVerificationStatus(VerificationStatus status, Pageable pageable);

    // Public listing: sirf VERIFIED + same city
    Page<InfluencerProfile> findByVerificationStatusAndCityIgnoreCase(
            VerificationStatus status, String city, Pageable pageable);
}
