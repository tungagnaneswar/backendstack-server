package com.example.backendstack.dto;

import com.example.backendstack.dto.InterviewerPersonalityDtos.InterviewerPersonalityPublicDto;

import java.time.Instant;
import java.util.List;

/**
 * Typed DTOs for ChatGPT-style live Voice AI interviews (OpenAI Realtime WebRTC + fallback rubric engine).
 */
public final class VoiceInterviewDtos {

    private VoiceInterviewDtos() {
    }

    public record VoiceStatusResponse(
            boolean realtimeEnabled,
            boolean aiEvaluationEnabled,
            String mode,
            String realtimeModel,
            List<String> availableVoices,
            String defaultPersonalityId,
            List<InterviewerPersonalityPublicDto> personalities
    ) {
    }

    public record VoiceTurnDto(String role, String text) {
    }

    public record CreateRealtimeSessionRequest(
            String sessionId,
            String questionId,
            String question,
            String category,
            List<String> expectedKeyPoints,
            String voice,
            String personalityId,
            String persona
    ) {
    }

    public record RealtimeSessionResponse(
            String sessionId,
            String clientSecret,
            Instant expiresAt,
            String model,
            String callUrl,
            String voice,
            String personalityId,
            String instructions
    ) {
    }

    public record VoiceFollowUpRequest(
            String sessionId,
            String question,
            String category,
            List<String> expectedKeyPoints,
            List<VoiceTurnDto> conversation,
            Integer durationSeconds,
            String personalityId,
            String persona
    ) {
    }

    public record VoiceFollowUpResponse(
            boolean shouldFollowUp,
            String replyText,
            String coachingHint,
            List<String> coveredTopics,
            List<String> missingTopics,
            String engine,
            String personalityId
    ) {
    }

    public record VoiceEvaluateRequest(
            String sessionId,
            String questionId,
            String question,
            String category,
            List<String> expectedKeyPoints,
            String suggestedAnswer,
            String transcript,
            List<VoiceTurnDto> conversation,
            Integer durationSeconds,
            String personalityId
    ) {
    }

    public record Reference(String title, String url) {}
    public record Rating(String rating) {}

    public record VoiceEvaluateResponse(
            int overallScore,
            int accuracy,
            int depth,
            int clarity,
            int confidence,
            int wpm,
            int fillerCount,
            List<String> fillerWords,
            List<String> coveredKeyPoints,
            List<String> missedKeyPoints,
            List<String> strengths,
            List<String> improvements,
            String detailedSummary,
            String refinedSampleAnswer,
            int application,
            int reasoning,
            java.util.Map<String,String> evidence,
            List<Reference> references,
            boolean saved,
            String engine,
            String personalityId
    ) {
    }

    public record TranscribeResponse(String text, String engine) {
    }
}
