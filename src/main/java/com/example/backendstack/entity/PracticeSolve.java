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
 * Learner personal problem checklist entry mapped to {@code public.practice_solves}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "practice_solves")
public class PracticeSolve {

    @EmbeddedId
    private Id id;

    @Column(name = "source", nullable = false)
    private String source;

    @Column(name = "solved_at", nullable = false)
    private Instant solvedAt;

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
