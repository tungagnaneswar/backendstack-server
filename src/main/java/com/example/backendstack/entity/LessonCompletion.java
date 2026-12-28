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
 * Learner lesson completion & XP award mapped to {@code public.lesson_completions}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "lesson_completions")
public class LessonCompletion {

    @EmbeddedId
    private Id id;

    @Column(name = "completed_at", nullable = false)
    private Instant completedAt;

    @Column(name = "xp", nullable = false)
    private Integer xp = 50;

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

        @Column(name = "lesson_id", nullable = false, columnDefinition = "uuid")
        private UUID lessonId;
}
}
