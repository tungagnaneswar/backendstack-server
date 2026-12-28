package com.example.backendstack.repository;

import com.example.backendstack.entity.AuthEntities.AuthRecord;
import com.example.backendstack.entity.AuthEntities.AuthSubject;
import com.example.backendstack.entity.AuthEntities.VerificationAccountTarget;
import com.example.backendstack.entity.AuthEntities.VerificationTarget;
import com.example.backendstack.entity.AuthEntities.VerifiedAccount;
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
 * <p>May invoke only {@code bs.*} security-definer functions and never touches
 * general application tables directly.
 */
@Repository
@RequiredArgsConstructor
public class AuthCredentialsRepository {

    @Qualifier("authJdbcTemplate")
    private final JdbcTemplate authJdbc;

    public Optional<AuthRecord> lookup(String email) {
        List<AuthRecord> rows = authJdbc.query(
                "SELECT id, password, access_version, email_verified FROM bs.lookup(?)",
                (rs, rowNum) -> new AuthRecord(
                        rs.getObject("id", UUID.class),
                        rs.getString("password"),
                        rs.getInt("access_version"),
                        rs.getBoolean("email_verified")
                ),
                email
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public AuthSubject register(String name, String email, String passwordHash) {
        return authJdbc.queryForObject(
                "SELECT id, access_version FROM bs.register(?, ?, ?)",
                (rs, rowNum) -> new AuthSubject(rs.getObject("id", UUID.class), rs.getInt("access_version")),
                name, email, passwordHash
        );
    }

    public boolean issue(UUID userId, int accessVersion, UUID sid, String digest, String previousDigest) {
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

    public Optional<VerificationTarget> createEmailVerification(UUID userId, String tokenHash, int ttlMinutes) {
        List<VerificationTarget> rows = authJdbc.query(
                "SELECT target_name, target_email FROM bs.create_email_verification(?, ?, ?)",
                (rs, rowNum) -> new VerificationTarget(
                        rs.getString("target_name"),
                        rs.getString("target_email")
                ),
                userId, tokenHash, ttlMinutes
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public Optional<VerificationAccountTarget> createEmailVerificationByEmail(
            String email,
            String tokenHash,
            int ttlMinutes
    ) {
        List<VerificationAccountTarget> rows = authJdbc.query(
                "SELECT target_user_id, target_name, target_email FROM bs.create_email_verification_by_email(?, ?, ?)",
                (rs, rowNum) -> new VerificationAccountTarget(
                        rs.getObject("target_user_id", UUID.class),
                        rs.getString("target_name"),
                        rs.getString("target_email")
                ),
                email, tokenHash, ttlMinutes
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public Optional<VerifiedAccount> verifyEmailToken(String tokenHash) {
        List<VerifiedAccount> rows = authJdbc.query(
                "SELECT verified_user_id, verified_email FROM bs.verify_email_token(?)",
                (rs, rowNum) -> new VerifiedAccount(
                        rs.getObject("verified_user_id", UUID.class),
                        rs.getString("verified_email")
                ),
                tokenHash
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public Optional<VerificationAccountTarget> createPasswordReset(
            String email,
            String tokenHash,
            int ttlMinutes,
            String clientIp
    ) {
        List<VerificationAccountTarget> rows = authJdbc.query(
                "SELECT reset_user_id, reset_user_name, reset_user_email FROM bs.create_password_reset(?, ?, ?, ?)",
                (rs, rowNum) -> new VerificationAccountTarget(
                        rs.getObject("reset_user_id", UUID.class),
                        rs.getString("reset_user_name"),
                        rs.getString("reset_user_email")
                ),
                email, tokenHash, ttlMinutes, clientIp
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public boolean resetPasswordWithToken(String tokenHash, String nextPasswordHash) {
        Boolean ok = authJdbc.queryForObject(
                "SELECT bs.reset_password_with_token(?, ?)",
                Boolean.class,
                tokenHash, nextPasswordHash
        );
        return Boolean.TRUE.equals(ok);
    }
}
