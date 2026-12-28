package com.example.backendstack.entity;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Learner pinned resource bookmark mapped to {@code public.pinned_resources}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "pinned_resources")
public class PinnedResource {

    @EmbeddedId
    private Id id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private static final long serialVersionUID = 1L;
        @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
        private UUID userId;

        @Column(name = "resource_id", nullable = false)
        private String resourceId;
}
}
