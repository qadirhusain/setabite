// ShopkeeperProfileRepository.java
package com.setabite.backend.shopkeeper.repository;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.Modifying;
import java.util.List;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface ShopkeeperProfileRepository extends JpaRepository<ShopkeeperProfile, UUID> {

    Optional<ShopkeeperProfile> findByUserId(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ShopkeeperProfile s where s.user.id = :userId")
    Optional<ShopkeeperProfile> findByUserIdForUpdate(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ShopkeeperProfile s where s.id = :id")
    Optional<ShopkeeperProfile> findByIdForUpdate(UUID id);

    Page<ShopkeeperProfile> findByVerificationStatusAndSubmittedAtIsNotNull(
            VerificationStatus status, Pageable pageable);

    long countByVerificationStatus(VerificationStatus status);

    long countByVerificationStatusAndSubmittedAtIsNotNull(VerificationStatus status);

    // ---------- homepage ----------
    @Query("select s from ShopkeeperProfile s join fetch s.user u where s.verificationStatus = :st " +
            "and u.enabled = true and lower(s.city) = lower(:city) order by s.rankScore desc, s.id")
    List<ShopkeeperProfile> topInCity(VerificationStatus st, String city, Pageable pageable);

    @Query("select s from ShopkeeperProfile s join fetch s.user u where s.verificationStatus = :st " +
            "and u.enabled = true and lower(s.city) = lower(:city) order by s.verifiedAt desc nulls last, s.id")
    List<ShopkeeperProfile> newInCity(VerificationStatus st, String city, Pageable pageable);

    @Query("select s from ShopkeeperProfile s join fetch s.user u where s.verificationStatus = :st " +
            "and u.enabled = true and lower(s.city) <> lower(:city) order by s.rankScore desc, s.id")
    List<ShopkeeperProfile> topOutsideCity(VerificationStatus st, String city, Pageable pageable);

    // ---------- rank job ----------
    @Query("select s from ShopkeeperProfile s where s.verificationStatus = :st order by s.id")
    Page<ShopkeeperProfile> findForRanking(VerificationStatus st, Pageable pageable);

    @Transactional
    @Modifying
    @Query("update ShopkeeperProfile s set s.rankScore = :score where s.id = :id")
    int updateRankScore(UUID id, double score);
}
