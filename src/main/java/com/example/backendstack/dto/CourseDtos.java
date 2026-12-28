package com.example.backendstack.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Typed request and response DTOs for {@code /api/courses} CRUD operations.
 */
public final class CourseDtos {

    private CourseDtos() {
    }

    public record CreateCourseRequest(
            String title,
            String description,
            BigDecimal price,
            @JsonProperty("thumbnail_url") String thumbnailUrl,
            @JsonProperty("duration_hours") BigDecimal durationHours,
            String level
    ) {
    }

    public record UpdateCourseRequest(
            String title,
            String description,
            BigDecimal price,
            @JsonProperty("thumbnail_url") String thumbnailUrl,
            @JsonProperty("duration_hours") BigDecimal durationHours,
            String level,
            @JsonProperty("is_published") Boolean isPublished
    ) {
    }

    public record CourseResponse(
            UUID id,
            String title,
            String description,
            BigDecimal price,
            @JsonProperty("thumbnail_url") String thumbnailUrl,
            @JsonProperty("duration_hours") BigDecimal durationHours,
            String level,
            @JsonProperty("is_published") Boolean isPublished,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt,
            @JsonProperty("deleted_at") Instant deletedAt
    ) {
    }
}
