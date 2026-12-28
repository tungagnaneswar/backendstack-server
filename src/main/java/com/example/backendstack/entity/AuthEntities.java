package com.example.backendstack.entity;

import java.util.UUID;

/**
 * Credential lookup & subject projections returned by PostgreSQL {@code bs.lookup} and {@code bs.register}.
 */
public final class AuthEntities {

    private AuthEntities() {
    }

    public record AuthRecord(UUID id, String passwordHash, int accessVersion, boolean emailVerified) {
    }

    public record AuthSubject(UUID id, int accessVersion) {
    }

    public record VerificationTarget(String name, String email) {
    }

    public record VerificationAccountTarget(UUID userId, String name, String email) {
    }

    public record VerifiedAccount(UUID userId, String email) {
    }
}
