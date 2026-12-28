package com.example.backendstack.dto;

import java.util.List;

/**
 * Typed request and response DTOs for superadmin & admin endpoints.
 */
public final class AdminDtos {

    private AdminDtos() {
    }

    public record UpdateAccessRequest(
            String role,
            List<String> permissions,
            Boolean suspended,
            Integer version
    ) {
    }

    public record AccessAccountResponse(
            int id,
            String name,
            String email,
            String role,
            List<String> permissions,
            boolean suspended,
            int version
    ) {
    }

    public record AccessPageResponse(
            List<String> permissions,
            List<AccessAccountResponse> accounts,
            boolean more
    ) {
    }

    public record AccessChangedResponse(boolean changed) {
    }
}
