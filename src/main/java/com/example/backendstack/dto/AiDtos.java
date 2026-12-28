package com.example.backendstack.dto;

import java.util.List;

/**
 * Typed request and response DTOs for Gemini AI interview prep and resume suggestion endpoints.
 */
public final class AiDtos {

    private AiDtos() {
    }

    public record GenerateQuestionsRequest(
            String role,
            String industry,
            String difficulty,
            Integer count,
            String personalityId
    ) {
    }

    public record GenerateQuestionsResponse(List<String> questions, String personalityId) {
    }

    public record EvaluateAnswerRequest(String role, String question, String answer) {
    }

    public record EvaluateAnswerResponse(Object evaluation) {
    }

    public record FallbackEvaluation(int score, String feedback) {
    }

    public record ResumeSuggestRequest(
            String type,
            String role,
            String company,
            String field,
            String tone,
            String currentText,
            List<String> skills
    ) {
    }

    public record ResumeSuggestResponse(List<String> suggestions) {
    }

    public record AiErrorResponse(String error) {
    }
}
