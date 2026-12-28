package com.example.backendstack.security;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;

/**
 * Issues and verifies HS256 access and refresh JWTs using two independent signing secrets
 * of at least 32 bytes each.
 */
@Component
@RequiredArgsConstructor
public class JwtUtil {

    private final AppProperties properties;
    private SecretKey accessKey;
    private SecretKey refreshKey;

    @PostConstruct
    void initKeys() {
        String accessSecret = properties.security().jwtSecret();
        String refreshSecret = properties.security().jwtRefreshSecret();

        if (accessSecret == null || refreshSecret == null
                || accessSecret.isBlank() || refreshSecret.isBlank()
                || Objects.equals(accessSecret, refreshSecret)
                || accessSecret.getBytes(StandardCharsets.UTF_8).length < 32
                || refreshSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Configure independent JWT_SECRET and JWT_REFRESH_SECRET of at least 32 bytes each.");
        }
        this.accessKey = Keys.hmacShaKeyFor(accessSecret.getBytes(StandardCharsets.UTF_8));
        this.refreshKey = Keys.hmacShaKeyFor(refreshSecret.getBytes(StandardCharsets.UTF_8));
    }

    public String createAccessToken(UUID userId, String sid) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(properties.security().accessTtlSeconds());
        return Jwts.builder()
                .claim("id", userId.toString())
                .claim("sid", sid)
                .claim("type", "access")
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(accessKey, Jwts.SIG.HS256)
                .compact();
    }

    public String createRefreshToken(UUID userId, String sid, int accessVersion) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(properties.security().refreshTtlSeconds());
        return Jwts.builder()
                .claim("id", userId.toString())
                .claim("sid", sid)
                .claim("access_version", accessVersion)
                .claim("type", "refresh")
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(refreshKey, Jwts.SIG.HS256)
                .compact();
    }

    public AccessClaims parseAccessToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(accessKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String type = claims.get("type", String.class);
        UUID id = parseUuidClaim(claims.get("id", String.class));
        String sid = claims.get("sid", String.class);
        Date exp = claims.getExpiration();

        if (!"access".equals(type) || exp == null || id == null || sid == null || !isUuid(sid)) {
            throw new JwtException("Invalid access token claims");
        }
        return new AccessClaims(id, sid);
    }

    public RefreshClaims parseRefreshToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(refreshKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String type = claims.get("type", String.class);
        UUID id = parseUuidClaim(claims.get("id", String.class));
        Integer accessVersion = claims.get("access_version", Integer.class);
        Date exp = claims.getExpiration();

        if (!"refresh".equals(type) || exp == null || id == null || accessVersion == null) {
            throw new JwtException("Invalid refresh token claims");
        }
        return new RefreshClaims(id, accessVersion);
    }

    private static UUID parseUuidClaim(String raw) {
        if (raw == null || raw.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static boolean isUuid(String value) {
        try {
            UUID.fromString(value);
            return value.length() == 36;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    public record AccessClaims(UUID id, String sid) {
    }

    public record RefreshClaims(UUID id, int accessVersion) {
    }
}
