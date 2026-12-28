package com.example.backendstack.repository;

import com.example.backendstack.entity.AuthEntities.AuthRecord;
import com.example.backendstack.entity.AuthEntities.AuthSubject;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Credential-only repository backed exclusively by {@code authJdbcTemplate} ({@code backendstack_auth}).
 *
 * <p>May invoke only the four {@code bs.*} credential functions and never touches
 * general application tables directly.
 */
@Repository
@RequiredArgsConstructor
public class AuthCredentialsRepository {

    @Qualifier("authJdbcTemplate")
    private final JdbcTemplate authJdbc;

    public Optional<AuthRecord> lookup(String email) {
        List<AuthRecord> rows = authJdbc.query(
                "SELECT id, password, access_version FROM bs.lookup(?)",
                (rs, rowNum) -> new AuthRecord(
                        rs.getInt("id"),
                        rs.getString("password"),
                        rs.getInt("access_version")
                ),
                email
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public AuthSubject register(String name, String email, String passwordHash) {
        return authJdbc.queryForObject(
                "SELECT id, access_version FROM bs.register(?, ?, ?)",
                (rs, rowNum) -> new AuthSubject(rs.getInt("id"), rs.getInt("access_version")),
                name, email, passwordHash
        );
    }

    public boolean issue(int userId, int accessVersion, UUID sid, String digest, String previousDigest) {
        Boolean ok = authJdbc.queryForObject(
                "SELECT bs.issue(?, ?, ?, ?, ?)",
                Boolean.class,
                userId, accessVersion, sid, digest, previousDigest
        );
        return Boolean.TRUE.equals(ok);
    }

    public void logout(String digest) {
        authJdbc.query("SELECT bs.logout(?)", rs -> null, digest);
    }
}
