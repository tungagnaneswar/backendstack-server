package com.example.backendstack.entity;

/**
 * Credential lookup & subject projections returned by PostgreSQL {@code bs.lookup} and {@code bs.register}.
 */
public final class AuthEntities {

    private AuthEntities() {
    }

    public record AuthRecord(int id, String passwordHash, int accessVersion) {
    }

    public record AuthSubject(int id, int accessVersion) {
    }
}
