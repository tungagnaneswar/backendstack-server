package com.example.backendstack.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.example.backendstack.security.UserPrincipal;

import java.time.Instant;
import java.util.List;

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

    public record UserResponse(
            int id,
            String email,
            String name,
            String role,
            List<String> permissions,
            @JsonProperty("created_at") Instant createdAt
    ) {
    }

    public record AuthUserResponse(UserResponse user) {
    }

    public record RefreshResponse(boolean success) {
    }

    public record TokenBundle(String accessToken, String refreshToken, UserPrincipal user) {
    }
}
