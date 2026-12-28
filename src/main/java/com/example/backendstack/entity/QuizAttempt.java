package com.example.backendstack.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Learner quiz attempt mapped to {@code public.quiz_attempts}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "quiz_attempts")
public class QuizAttempt {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "quiz_id", nullable = false, columnDefinition = "uuid")
    private UUID quizId;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;
}
