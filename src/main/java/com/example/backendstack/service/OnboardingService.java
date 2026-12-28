package com.example.backendstack.service;

import com.example.backendstack.dto.InterviewerPersonality;
import com.example.backendstack.dto.OnboardingDtos.OnboardingResponse;
import com.example.backendstack.dto.OnboardingDtos.SaveOnboardingRequest;
import com.example.backendstack.repository.UserOnboardingRepository;
import com.example.backendstack.repository.UserOnboardingRepository.OnboardingRecord;
import com.example.backendstack.util.ValidationUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Manages required learner onboarding choices ({@code public.user_onboarding})
 * and resolves personalized track entry points.
 */
@Service
@RequiredArgsConstructor
public class OnboardingService {

    private static final Set<String> VALID_STAGES = Set.of(
            "student", "early_dev", "career_switcher", "interview_prep"
    );

    private static final Map<String, String> TRACK_START_ROUTES = Map.of(
            "java", "/courses/java/first-java-program",
            "databases", "/courses/databases/introduction-to-sql-databases",
            "system-design", "/courses/system-design/introduction-to-system-design",
            "practice", "/practice/java"
    );

    private static final Set<Integer> VALID_DAILY_MINUTES = Set.of(15, 30, 60);

    private final UserOnboardingRepository onboardingRepository;
    private final InterviewerPersonalityRegistry personalityRegistry;

    public boolean isCompleted(UUID userId) {
        return onboardingRepository.findByUserId(userId).isPresent();
    }

    public OnboardingResponse getForUser(UUID userId) {
        Optional<OnboardingRecord> existing = onboardingRepository.findByUserId(userId);
        if (existing.isEmpty()) {
            return new OnboardingResponse(
                    false,
                    null,
                    null,
                    personalityRegistry.getDefault().id(),
                    null,
                    "/courses/java/first-java-program",
                    null
            );
        }
        return toResponse(existing.get());
    }

    public OnboardingResponse saveForUser(UUID userId, SaveOnboardingRequest request) {
        ValidationUtil.require(request != null, "Onboarding preferences are required.");

        String stage = normalize(request.experienceStage());
        ValidationUtil.require(stage != null && VALID_STAGES.contains(stage),
                "Please select your experience stage.");

        String track = normalize(request.primaryTrack());
        ValidationUtil.require(track != null && TRACK_START_ROUTES.containsKey(track),
                "Please choose a starting learning track.");

        ValidationUtil.require(request.preferredPersonalityId() != null
                        && !request.preferredPersonalityId().isBlank(),
                "Please select a preferred AI interviewer style.");
        InterviewerPersonality personality = personalityRegistry.requireById(request.preferredPersonalityId());

        Integer dailyMins = request.dailyGoalMinutes();
        ValidationUtil.require(dailyMins != null && VALID_DAILY_MINUTES.contains(dailyMins),
                "Please choose a daily target (15, 30, or 60 minutes).");

        OnboardingRecord saved = onboardingRepository.save(
                userId, stage, track, personality.id(), dailyMins
        );
        return toResponse(saved);
    }

    private static OnboardingResponse toResponse(OnboardingRecord rec) {
        String href = TRACK_START_ROUTES.getOrDefault(
                rec.primaryTrack(), "/courses/java/first-java-program");
        return new OnboardingResponse(
                true,
                rec.experienceStage(),
                rec.primaryTrack(),
                rec.preferredPersonalityId(),
                rec.dailyGoalMinutes(),
                href,
                rec.completedAt()
        );
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String trimmed = value.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }
}
