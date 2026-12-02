package com.setabite.backend.user.dto;

import com.setabite.backend.user.enums.Role;
import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class AdminUserDtos {
    private AdminUserDtos() {}

    public record AdminUserView(
            UUID id, String name, String email, Role role, boolean enabled, Instant createdAt,
            Instant disabledAt, String disabledReason,
            VerificationStatus verificationStatus, String city, String shopName) {}

    public record DisableUserRequest(@NotBlank @Size(max = 500) String reason) {}
}