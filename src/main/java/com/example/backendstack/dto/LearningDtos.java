package com.example.backendstack.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Typed request and response DTOs for {@code /api/learning/**} endpoints.
 */
public final class LearningDtos {

    private LearningDtos() {
    }

    public record ContactRequest(
            String firstName,
            String lastName,
            String email,
            String institution,
            String message
    ) {
    }

    public record ImportGuestRequest(
            List<String> lessons,
            List<String> pins,
            List<String> solved
    ) {
    }

    public record ImportGuestResponse(int added) {
    }

    public record PasswordChangeRequest(String current, String replacement) {
    }

    public record LessonRefRequest(String course, String lesson) {
    }

    public record SaveListRequest(Boolean saved) {
    }

    public record ThemeUpdateRequest(Boolean darkMode) {
    }

    public record DraftResponse(String code, int version) {
    }

    public record SaveDraftRequest(String code, Integer version) {
    }

    public record DraftVersionResponse(int version) {
    }

    public record PracticeAttemptRequest(
            String requestId,
            Integer revision,
            String mode,
            Integer duration,
            List<String> statuses,
            String interruption
    ) {
    }

    public record QuizSubmitRequest(List<Integer> choices) {
    }

    public record QuizSubmitResponse(List<Map<String, Object>> review, long score) {
    }

    public record InterviewAnswerRequest(
            String questionId,
            String answer,
            String sessionId,
            String personalityId,
            Integer score,
            String feedback
    ) {
    }

    public record LearningStateResponse(
            Instant joined,
            List<String> pins,
            List<String> solved,
            List<String> badges,
            Object darkMode,
            Object lessons
    ) {
    }
}
