package com.example.backendstack.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Typed request and response DTOs for learner profile management.
 */
public final class ProfileDtos {

    private ProfileDtos() {
    }

    public record ProfileUpdateRequest(
            String firstName,
            String lastName,
            String phone,
            String bio,
            @JsonProperty("avatar_url") String avatarUrl,
            Map<String, Object> preferences,
            Map<String, Object> notifications
    ) {
    }

    public record ProfileResponse(
            UUID id,
            @JsonProperty("user_id") UUID userId,
            String phone,
            String bio,
            @JsonProperty("avatar_url") String avatarUrl,
            Object preferences,
            Object notifications,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt,
            String firstName,
            String lastName,
            String email,
            String role
    ) {
    }
}
