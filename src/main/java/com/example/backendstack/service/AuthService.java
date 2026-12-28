package com.example.backendstack.service;

import com.example.backendstack.dto.AuthDtos.TokenBundle;
import com.example.backendstack.entity.AuthEntities.AuthRecord;
import com.example.backendstack.entity.AuthEntities.AuthSubject;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.exception.GlobalExceptionHandler;
import com.example.backendstack.mapper.ProfileMapper;
import com.example.backendstack.repository.AuthCredentialsRepository;
import com.example.backendstack.repository.UserRepository;
import com.example.backendstack.util.CryptoUtil;
import com.example.backendstack.security.JwtUtil;
import com.example.backendstack.security.SessionContext;
import io.jsonwebtoken.JwtException;
import org.springframework.dao.DataAccessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/**
 * Handles BCrypt password authentication, registration, and single-use refresh token rotation.
 */
@Service
public class AuthService {

    private final AuthCredentialsRepository credentials;
    private final UserRepository userRepository;
    private final ProfileMapper profileMapper;
    private final TransactionTemplate txTemplate;
    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;

    public AuthService(
            AuthCredentialsRepository credentials,
            UserRepository userRepository,
            ProfileMapper profileMapper,
            PlatformTransactionManager transactionManager,
            JwtUtil jwtUtil,
            PasswordEncoder passwordEncoder
    ) {
        this.credentials = credentials;
        this.userRepository = userRepository;
        this.profileMapper = profileMapper;
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.jwtUtil = jwtUtil;
        this.passwordEncoder = passwordEncoder;
    }

    public TokenBundle login(String email, String password) {
        AuthRecord record = credentials.lookup(email)
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password."));
        if (!passwordEncoder.matches(password, record.passwordHash())) {
            throw ApiException.unauthorized("Invalid email or password.");
        }
        return generateTokens(record.id(), record.accessVersion(), null);
    }

    public TokenBundle register(String name, String email, String password) {
        String hash = passwordEncoder.encode(password);
        AuthSubject created;
        try {
            created = credentials.register(name, email, hash);
        } catch (DataAccessException ex) {
            if ("23505".equals(GlobalExceptionHandler.extractSqlState(ex))) {
                throw ApiException.conflict("Account already registered.");
            }
            throw ApiException.serviceUnavailable("Authentication service unavailable.");
        }
        return generateTokens(created.id(), created.accessVersion(), null);
    }

    public TokenBundle refresh(String refreshToken) {
        JwtUtil.RefreshClaims claims;
        try {
            claims = jwtUtil.parseRefreshToken(refreshToken);
        } catch (JwtException ex) {
            throw ApiException.unauthorized("Session expired.");
        }
        return generateTokens(claims.id(), claims.accessVersion(), CryptoUtil.sha256Hex(refreshToken));
    }

    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        credentials.logout(CryptoUtil.sha256Hex(refreshToken));
    }

    private TokenBundle generateTokens(int userId, int accessVersion, String previousDigest) {
        UUID sid = UUID.randomUUID();
        String sidStr = sid.toString();
        String accessToken = jwtUtil.createAccessToken(userId, sidStr);
        String refreshToken = jwtUtil.createRefreshToken(userId, sidStr, accessVersion);

        boolean issued = credentials.issue(userId, accessVersion, sid,
                CryptoUtil.sha256Hex(refreshToken), previousDigest);
        if (!issued) {
            throw ApiException.unauthorized("Session expired.");
        }

        UserPrincipal user = SessionContext.runWithSession(sidStr, () ->
                txTemplate.execute(status -> userRepository.findCurrentActor().map(profileMapper::toPrincipal)))
                .orElseThrow(() -> ApiException.unauthorized("Session expired."));

        return new TokenBundle(accessToken, refreshToken, user);
    }
}
