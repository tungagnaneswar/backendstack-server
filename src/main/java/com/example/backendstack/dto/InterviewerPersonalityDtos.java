package com.example.backendstack.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Public API DTOs for the configurable AI Interviewer Personality System and
 * locked session lifecycle. Prompt instructions remain strictly server-side.
 */
public final class InterviewerPersonalityDtos {

    private InterviewerPersonalityDtos() {
    }

    public record VoiceProfileResponse(
            String toneDescription,
            String previewSampleText,
            String defaultVoiceProvider,
            Map<String, String> providerVoices,
            String preferredOpenAiVoice,
            double pitch,
            double speakingSpeed,
            String speakingSpeedLabel
    ) {
    }

    public record InterviewerPersonalityPublicDto(
            String id,
            String name,
            String tagline,
            String description,
            List<String> characteristics,
            String communicationStyle,
            VoiceProfileResponse voiceCharacteristics,
            double speakingSpeed,
            String speakingSpeedLabel,
            String formalityLevel,
            String emotionalExpressiveness,
            String humourLevel,
            List<String> conversationBehaviour,
            List<String> interviewBehaviour,
            String openingGreetingTemplate,
            String debriefIntroPrefix,
            boolean isDefault
    ) {
    }

    public record PersonalityCatalogResponse(
            String defaultPersonalityId,
            List<InterviewerPersonalityPublicDto> personalities
    ) {
    }

    public record StartVoiceSessionRequest(
            String questionId,
            String question,
            String category,
            List<String> expectedKeyPoints,
            String personalityId,
            String mode,
            Boolean adaptive,
            String voiceOverride
    ) {
    }

    public record VoiceSessionStateResponse(
            String sessionId,
            InterviewerPersonalityPublicDto personality,
            String resolvedVoice,
            String openingGreeting,
            String mode,
            boolean locked,
            boolean persisted,
            Instant startedAt,
            String openingQuestion,
            String level,
            String hint
    ) {
    }
}
