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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;

/**
 * Immutable revision of a practice problem mapped to {@code public.problem_versions}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "problem_versions")
public class ProblemVersion {

    @EmbeddedId
    private Id id;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "difficulty", nullable = false)
    private String difficulty;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "task", nullable = false)
    private String task;

    @Column(name = "description", nullable = false)
    private String description;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "examples", nullable = false, columnDefinition = "jsonb")
    private List<Object> examples = List.of();

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "constraints", nullable = false, columnDefinition = "text[]")
    private List<String> constraints = List.of();

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "hints", nullable = false, columnDefinition = "text[]")
    private List<String> hints = List.of();

    @Column(name = "starter", nullable = false)
    private String starter;

    @Column(name = "solution", nullable = false)
    private String solution;

    @Column(name = "reference_code")
    private String referenceCode;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "review_criteria", nullable = false, columnDefinition = "text[]")
    private List<String> reviewCriteria = List.of();

    @Column(name = "published_at")
    private Instant publishedAt;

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
        @Column(name = "problem_id", nullable = false)
        private String problemId;

        @Column(name = "revision", nullable = false)
        private Integer revision;
}
}
