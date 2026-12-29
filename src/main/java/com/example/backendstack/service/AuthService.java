package com.example.backendstack.service;

import com.example.backendstack.config.AppProperties;
import com.example.backendstack.dto.AuthDtos.RegisterResponse;
import com.example.backendstack.dto.AuthDtos.TokenBundle;
import com.example.backendstack.dto.AuthDtos.VerifyEmailResponse;
import com.example.backendstack.entity.AuthEntities.AuthRecord;
import com.example.backendstack.entity.AuthEntities.VerificationAccountTarget;
import com.example.backendstack.entity.AuthEntities.VerifiedAccount;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.exception.GlobalExceptionHandler;
import com.example.backendstack.mapper.ProfileMapper;
import com.example.backendstack.repository.AuthCredentialsRepository;
import com.example.backendstack.repository.UserRepository;
import com.example.backendstack.security.JwtUtil;
import com.example.backendstack.security.SessionContext;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.service.email.EmailService;
import com.example.backendstack.util.CryptoUtil;
import com.example.backendstack.util.RateLimiterUtil;
import io.jsonwebtoken.JwtException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.DataAccessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Handles BCrypt password authentication, registration with email verification,
 * single-use refresh token rotation, and token-verified password resets.
 */
@Slf4j
@Service
public class AuthService {

    private static final SecureRandom TOKEN_RANDOM = new SecureRandom();
    private static final Pattern OPAQUE_TOKEN_RX = Pattern.compile("^[A-Za-z0-9_-]{32,128}$");
    private static final Duration EMAIL_WINDOW = Duration.ofMinutes(15);

    private final AuthCredentialsRepository credentials;
    private final UserRepository userRepository;
    private final ProfileMapper profileMapper;
    private final OnboardingService onboardingService;
    private final TransactionTemplate txTemplate;
    private final TransactionTemplate registrationTx;
    private final TaskExecutor mailExecutor;
    private final String dummyHash;
    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final AppProperties properties;
    private final RateLimiterUtil rateLimiter;

    public AuthService(
            AuthCredentialsRepository credentials,
            UserRepository userRepository,
            ProfileMapper profileMapper,
            OnboardingService onboardingService,
            PlatformTransactionManager transactionManager,
            @Qualifier("authTransactionManager") PlatformTransactionManager authManager,
            @Qualifier("authMailExecutor") TaskExecutor mailExecutor,
            JwtUtil jwtUtil,
            PasswordEncoder passwordEncoder,
            EmailService emailService,
            AppProperties properties,
            RateLimiterUtil rateLimiter
    ) {
        this.credentials = credentials;
        this.userRepository = userRepository;
        this.profileMapper = profileMapper;
        this.onboardingService = onboardingService;
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.registrationTx = new TransactionTemplate(authManager);
        this.mailExecutor = mailExecutor;
        this.dummyHash = passwordEncoder.encode(generateOpaqueToken());
        this.jwtUtil = jwtUtil;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
        this.properties = properties;
        this.rateLimiter = rateLimiter;
    }

    public TokenBundle login(String email, String password, String clientIp) {
        if (rateLimiter.isLimited("auth-login-ip", clientIp, EMAIL_WINDOW, 60)
                || rateLimiter.isLimited("auth-login-email", CryptoUtil.sha256Hex(email), EMAIL_WINDOW, 15)) {
            throw ApiException.tooManyRequests("Too many sign-in attempts. Try again in 15 minutes.");
        }
        AuthRecord record = credentials.lookup(email).orElse(null);
        boolean matches = passwordEncoder.matches(password, record == null ? dummyHash : record.passwordHash());
        if (record == null || !matches) {
            throw ApiException.unauthorized("Invalid email or password.");
        }
        if (!record.emailVerified()) {
            throw ApiException.forbidden(
                    "Please verify your email address before signing in.",
                    "EMAIL_NOT_VERIFIED"
            );
        }
        return generateTokens(record.id(), record.accessVersion(), null);
    }

    public RegisterResponse register(String name, String email, String password, String clientIp) {
        if (rateLimiter.isLimited("auth-register-ip", clientIp, EMAIL_WINDOW, 15)
                || rateLimiter.isLimited("auth-register-email", CryptoUtil.sha256Hex(email), EMAIL_WINDOW, 4)) {
            throw ApiException.tooManyRequests("Too many registration attempts. Try again in 15 minutes.");
        }

        RegisterResponse response = new RegisterResponse(true, email,
                "Check your inbox for a verification link. If you already have an account, sign in or reset your password.");
        String hash = passwordEncoder.encode(password);
        int ttlMinutes = verificationMinutes();
        String rawToken = generateOpaqueToken();
        String digest = CryptoUtil.sha256Hex(rawToken);
        try {
            registrationTx.executeWithoutResult(status -> {
                var created = credentials.register(name, email, hash);
                credentials.createEmailVerification(created.id(), digest, ttlMinutes)
                        .orElseThrow(() -> ApiException.serviceUnavailable("Unable to start verification."));
            });
        } catch (DataAccessException ex) {
            if ("23505".equals(GlobalExceptionHandler.extractSqlState(ex))) {
                return response;
            }
            throw ApiException.serviceUnavailable("Authentication service unavailable.");
        }

        // Only dispatch after commit. The same public response covers new and existing accounts.
        dispatchMail(() -> emailService.sendSignupVerification(email, name, rawToken, ttlMinutes));
        return response;
    }

    private int verificationMinutes() {
        return properties.email() != null && properties.email().verificationTtlMinutes() > 0
                ? properties.email().verificationTtlMinutes() : 1440;
    }

    private void dispatchMail(Runnable send) {
        try {
            mailExecutor.execute(() -> {
                try {
                    send.run();
                } catch (RuntimeException ex) {
                    log.error("Account email delivery failed ({})", ex.getClass().getSimpleName());
                }
            });
        } catch (TaskRejectedException ex) {
            log.error("Account email delivery queue is full");
        }
    }

    public VerifyEmailResponse verifyEmail(String rawToken, String clientIp) {
        if (rateLimiter.isLimited("auth-verify-email", clientIp, EMAIL_WINDOW, 20)) {
            throw ApiException.tooManyRequests("Too many verification attempts. Please wait a few minutes.");
        }
        String token = rawToken != null ? rawToken.trim() : "";
        if (!OPAQUE_TOKEN_RX.matcher(token).matches()) {
            throw ApiException.badRequest("Verification link is invalid or has expired.");
        }

        Optional<VerifiedAccount> verified = credentials.verifyEmailToken(CryptoUtil.sha256Hex(token));
        VerifiedAccount account = verified.orElseThrow(
                () -> ApiException.badRequest("Verification link is invalid or has expired.")
        );
        return new VerifyEmailResponse(
                true,
                account.email(),
                "Email verified successfully. You can now sign in."
        );
    }

    public void resendVerification(String email, String clientIp) {
        if (rateLimiter.isLimited("auth-resend-ip", clientIp, EMAIL_WINDOW, 8)
                || rateLimiter.isLimited("auth-resend-email", CryptoUtil.sha256Hex(email), EMAIL_WINDOW, 3)) {
            throw ApiException.tooManyRequests("Please wait a few minutes before requesting another verification email.");
        }

        int ttlMinutes = verificationMinutes();
        String rawToken = generateOpaqueToken();
        String tokenHash = CryptoUtil.sha256Hex(rawToken);

        Optional<VerificationAccountTarget> target =
                credentials.createEmailVerificationByEmail(email, tokenHash, ttlMinutes);
        target.ifPresent(recipient -> dispatchMail(() ->
                emailService.sendSignupVerification(recipient.email(), recipient.name(), rawToken, ttlMinutes)));
    }

    public void requestPasswordReset(String email, String clientIp) {
        if (rateLimiter.isLimited("auth-forgot-ip", clientIp, EMAIL_WINDOW, 8)
                || rateLimiter.isLimited("auth-forgot-email", CryptoUtil.sha256Hex(email), EMAIL_WINDOW, 3)) {
            throw ApiException.tooManyRequests("Please wait a few minutes before requesting another password reset.");
        }

        int ttlMinutes = properties.email() != null && properties.email().resetTtlMinutes() > 0
                ? properties.email().resetTtlMinutes()
                : 30;
        String rawToken = generateOpaqueToken();
        String tokenHash = CryptoUtil.sha256Hex(rawToken);

        Optional<VerificationAccountTarget> target =
                credentials.createPasswordReset(email, tokenHash, ttlMinutes, clientIp);
        target.ifPresent(recipient -> dispatchMail(() ->
                emailService.sendPasswordReset(recipient.email(), recipient.name(), rawToken, ttlMinutes)));
    }

    public void resetPassword(String rawToken, String newPassword, String clientIp) {
        if (rateLimiter.isLimited("auth-reset-ip", clientIp, EMAIL_WINDOW, 10)) {
            throw ApiException.tooManyRequests("Too many password reset attempts. Please wait a few minutes.");
        }
        String token = rawToken != null ? rawToken.trim() : "";
        if (!OPAQUE_TOKEN_RX.matcher(token).matches()) {
            throw ApiException.badRequest("Reset link is invalid or has expired.");
        }

        String nextHash = passwordEncoder.encode(newPassword);
        boolean reset = credentials.resetPasswordWithToken(CryptoUtil.sha256Hex(token), nextHash);
        if (!reset) {
            throw ApiException.badRequest("Reset link is invalid or has expired.");
        }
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

    private TokenBundle generateTokens(UUID userId, int accessVersion, String previousDigest) {
        UUID sid = UUID.randomUUID();
        String sidStr = sid.toString();
        String accessToken = jwtUtil.createAccessToken(userId, sidStr);
        String refreshToken = jwtUtil.createRefreshToken(userId, sidStr, accessVersion);

        boolean issued = credentials.issue(userId, accessVersion, sid,
                CryptoUtil.sha256Hex(refreshToken), previousDigest);
        if (!issued) {
            throw ApiException.unauthorized("Session expired.");
        }

        record ActorSessionState(UserPrincipal user, boolean onboardingCompleted) {
        }
        ActorSessionState state = SessionContext.runWithSession(sidStr, () ->
                txTemplate.execute(status -> userRepository.findCurrentActor()
                        .map(actor -> {
                            UserPrincipal principal = profileMapper.toPrincipal(actor);
                            boolean onboardingCompleted = onboardingService.isCompleted(principal.id());
                            return new ActorSessionState(principal, onboardingCompleted);
                        })))
                .orElseThrow(() -> ApiException.unauthorized("Session expired."));

        return new TokenBundle(accessToken, refreshToken, state.user(), state.onboardingCompleted());
    }

    private static String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        TOKEN_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
