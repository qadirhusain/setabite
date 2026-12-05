package com.setabite.backend.influencer.repository;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.Modifying;
import java.util.List;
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

    // ---------- homepage ----------
    @Query("select p from InfluencerProfile p join fetch p.user u where p.verificationStatus = :s " +
            "and u.enabled = true and lower(p.city) = lower(:city) order by p.rankScore desc, p.id")
    List<InfluencerProfile> topInCity(VerificationStatus s, String city, Pageable pageable);

    @Query("select p from InfluencerProfile p join fetch p.user u where p.verificationStatus = :s " +
            "and u.enabled = true and lower(p.city) = lower(:city) order by p.verifiedAt desc nulls last, p.id")
    List<InfluencerProfile> newInCity(VerificationStatus s, String city, Pageable pageable);

    @Query("select p from InfluencerProfile p join fetch p.user u where p.verificationStatus = :s " +
            "and u.enabled = true and lower(p.city) = lower(:city) and p.feePerVideo is not null " +
            "order by p.feePerVideo asc, p.id")
    List<InfluencerProfile> cheapInCity(VerificationStatus s, String city, Pageable pageable);

    @Query("select p from InfluencerProfile p join fetch p.user u where p.verificationStatus = :s " +
            "and u.enabled = true and lower(p.city) <> lower(:city) order by p.rankScore desc, p.id")
    List<InfluencerProfile> topOutsideCity(VerificationStatus s, String city, Pageable pageable);

    @Query("select p from InfluencerProfile p join fetch p.user u where p.verificationStatus = :s " +
            "and u.enabled = true order by p.rankScore desc, p.id")
    List<InfluencerProfile> topAnywhere(VerificationStatus s, Pageable pageable);

    @Query("select lower(p.city) from InfluencerProfile p where p.verificationStatus = :s group by lower(p.city)")
    List<String> findCities(VerificationStatus s);

    // ---------- rank job ----------
    @Query("select p from InfluencerProfile p where p.verificationStatus = :s order by p.id")
    Page<InfluencerProfile> findForRanking(VerificationStatus s, Pageable pageable);

    @Transactional
    @Modifying
    @Query("update InfluencerProfile p set p.rankScore = :score where p.id = :id")
    int updateRankScore(UUID id, double score);
}
