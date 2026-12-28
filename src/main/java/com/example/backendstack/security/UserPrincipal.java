package com.example.backendstack.security;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Authenticated account entity loaded fresh from PostgreSQL via {@code bs.actor()}.
 *
 * <p>Role and permissions are never read from JWT claims; they always reflect
 * the live database row at request time.
 */
public record UserPrincipal(
        UUID id,
        String email,
        String name,
        String role,
        List<String> permissions,
        Instant createdAt,
        boolean emailVerified
) {
    public boolean isSuperadmin() {
        return "superadmin".equals(role);
    }

    public boolean isAdmin() {
        return "admin".equals(role);
    }
}
