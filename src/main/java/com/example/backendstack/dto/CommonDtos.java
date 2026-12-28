package com.example.backendstack.dto;

/**
 * Shared lightweight DTOs for health, status messages, and legacy error payloads.
 */
public final class CommonDtos {

    private CommonDtos() {
    }

    public record HealthResponse(String message, String status) {
    }

    public record MessageResponse(String message) {
    }

    public record LegacyErrorResponse(String message) {
    }
}
