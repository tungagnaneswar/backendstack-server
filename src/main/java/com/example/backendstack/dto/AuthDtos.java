package com.example.backendstack.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.example.backendstack.security.UserPrincipal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Typed request and response DTOs for authentication endpoints.
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(String email, String password) {
    }

    public record RegisterRequest(String name, String email, String password) {
    }

    public record RegisterResponse(
            boolean verificationRequired,
            String email,
            String message
    ) {
    }

    public record VerifyEmailRequest(String token) {
    }

    public record VerifyEmailResponse(
            boolean verified,
            String email,
            String message
    ) {
    }

    public record ResendVerificationRequest(String email) {
    }

    public record ForgotPasswordRequest(String email) {
    }

    public record ResetPasswordRequest(String token, String password) {
    }

    public record UserResponse(
            UUID id,
            String email,
            String name,
            String role,
            List<String> permissions,
            @JsonProperty("created_at") Instant createdAt,
            boolean onboardingCompleted,
            boolean emailVerified
    ) {
    }

    public record AuthUserResponse(UserResponse user) {
    }

    public record RefreshResponse(boolean success) {
    }

    public record TokenBundle(
            String accessToken,
            String refreshToken,
            UserPrincipal user,
            boolean onboardingCompleted
    ) {
    }
}
