package com.setabite.backend.user.entity;

import com.setabite.backend.user.enums.Role;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "google_sub", unique = true, length = 64)
    private String googleSub;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "disabled_at")
    private Instant disabledAt;

    @Column(name = "disabled_by")
    private UUID disabledBy;

    @Column(name = "disabled_reason", length = 500)
    private String disabledReason;

    /** Email OTP se (ya Google/password-reset se) verify hua. False ho to login nahi. */
    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    /** Password badalne ka time: isse pehle ke saare JWT invalid maane jaate hain */
    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;
}
