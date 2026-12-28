package com.example.backendstack.dto;

import java.time.Instant;

/**
 * Typed DTOs for required learner onboarding preferences and personalized launch guidance.
 */
public final class OnboardingDtos {

    private OnboardingDtos() {
    }

    public record SaveOnboardingRequest(
            String experienceStage,
            String primaryTrack,
            String preferredPersonalityId,
            Integer dailyGoalMinutes
    ) {
    }

    public record OnboardingResponse(
            boolean completed,
            String experienceStage,
            String primaryTrack,
            String preferredPersonalityId,
            Integer dailyGoalMinutes,
            String recommendedHref,
            Instant completedAt
    ) {
    }
}
