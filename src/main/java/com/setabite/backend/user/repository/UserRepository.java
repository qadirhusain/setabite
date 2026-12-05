package com.setabite.backend.user.repository;

import com.setabite.backend.user.entity.User;
import com.setabite.backend.user.enums.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);
    Optional<User> findByGoogleSub(String googleSub);

    long countByRole(Role role);
    long countByEnabled(boolean enabled);

    /** Khaali = password kabhi nahi badla */
    @Query("select u.passwordChangedAt from User u where u.id = :id")
    Optional<Instant> findPasswordChangedAt(UUID id);

    /** Jo signup ke baad kabhi verify nahi hue (spam/pre-registration) */
    @Modifying
    @Query("delete from User u where u.emailVerified = false and u.createdAt < :before and u.role <> :admin")
    int deleteStaleUnverified(Instant before, Role admin);
}