package com.example.backendstack.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Persisted learner onboarding choices mapped to {@code public.user_onboarding}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "user_onboarding")
public class UserOnboarding {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true, columnDefinition = "uuid")
    private UUID userId;

    @PrePersist
    void prePersist() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }

    @Column(name = "experience_stage", nullable = false)
    private String experienceStage;

    @Column(name = "primary_track", nullable = false)
    private String primaryTrack;

    @Column(name = "preferred_personality_id", nullable = false)
    private String preferredPersonalityId = "friendly_conversational";

    @Column(name = "daily_goal_minutes", nullable = false)
    private Integer dailyGoalMinutes = 30;

    @Column(name = "completed_at", nullable = false)
    private Instant completedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
