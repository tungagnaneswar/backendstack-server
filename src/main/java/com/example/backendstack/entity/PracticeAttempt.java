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
 * Browser practice run or submission attempt mapped to {@code public.practice_attempts}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "practice_attempts")
public class PracticeAttempt {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "request_id", nullable = false, columnDefinition = "uuid")
    private UUID requestId;

    @Column(name = "problem_id", nullable = false)
    private String problemId;

    @Column(name = "revision", nullable = false)
    private Integer revision;

    @Column(name = "mode", nullable = false)
    private String mode;

    @Column(name = "outcome", nullable = false)
    private String outcome;

    @Column(name = "duration_ms")
    private Integer durationMs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
