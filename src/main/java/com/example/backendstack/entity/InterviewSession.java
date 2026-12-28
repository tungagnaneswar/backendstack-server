package com.example.backendstack.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Opt-in or active mock interview session mapped to {@code public.interview_sessions}.
 * Persists the immutable {@code personality_id} chosen at session start.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "interview_sessions")
public class InterviewSession {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "role", nullable = false)
    private String role;

    @Column(name = "industry")
    private String industry;

    @Column(name = "difficulty")
    private String difficulty;

    @Column(name = "mode", nullable = false)
    private String mode;

    @Column(name = "personality_id", nullable = false)
    private String personalityId = "friendly_conversational";

    @Column(name = "personality_name", nullable = false)
    private String personalityName = "Friendly & Conversational";

    @Column(name = "voice_id")
    private String voiceId;

    @Column(name = "question_id", columnDefinition = "uuid")
    private UUID questionId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "personality_snapshot", columnDefinition = "jsonb")
    private Map<String, Object> personalitySnapshot = new LinkedHashMap<>();

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;
}
