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
 * Optimistically locked code draft mapped to {@code public.practice_drafts}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "practice_drafts")
public class PracticeDraft {

    @EmbeddedId
    private Id id;

    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "lock_version", nullable = false)
    private Integer lockVersion = 1;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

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

        @Column(name = "problem_id", nullable = false)
        private String problemId;
}
}
