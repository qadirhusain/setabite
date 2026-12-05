package com.setabite.backend.security.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Logout kiya hua JWT (jti). Token expire hote hi row bekaar ho jaati hai, cleanup job hata deta hai. */
@Entity
@Table(name = "revoked_tokens")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class RevokedToken {

    @Id
    @Column(length = 64)
    private String jti;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at", nullable = false)
    private Instant revokedAt = Instant.now();
}
