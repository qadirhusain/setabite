// ShopkeeperProfileRepository.java
package com.setabite.backend.shopkeeper.repository;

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
}