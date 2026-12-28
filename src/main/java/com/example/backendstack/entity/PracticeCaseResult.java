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
import java.util.UUID;

/**
 * Per-case outcome of a practice attempt mapped to {@code public.practice_case_results}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "practice_case_results")
public class PracticeCaseResult {

    @EmbeddedId
    private Id id;

    @Column(name = "problem_id", nullable = false)
    private String problemId;

    @Column(name = "revision", nullable = false)
    private Integer revision;

    @Column(name = "status", nullable = false)
    private String status;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private static final long serialVersionUID = 1L;
        @Column(name = "attempt_id", nullable = false, columnDefinition = "uuid")
        private UUID attemptId;

        @Column(name = "position", nullable = false)
        private Integer position;
}
}
