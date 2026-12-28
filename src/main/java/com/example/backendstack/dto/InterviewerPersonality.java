package com.example.backendstack.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;

/**
 * Reusable, extensible configuration domain object defining an AI Interviewer Personality.
 * Separated from core interview lifecycle and unbiased technical evaluation logic.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record InterviewerPersonality(
        String id,
        String name,
        String tagline,
        String description,
        List<String> characteristics,
        String communicationStyle,
        VoiceCharacteristics voiceCharacteristics,
        double speakingSpeed,
        String speakingSpeedLabel,
        String formalityLevel,
        String emotionalExpressiveness,
        String humourLevel,
        List<String> conversationBehaviour,
        List<String> interviewBehaviour,
        String systemPromptInstructions,
        CoachingPhrasing coachingPhrasing,
        boolean isDefault
) {
    /**
     * Provider-agnostic voice metadata compatible with OpenAI Realtime, browser SpeechSynthesis,
     * and future external TTS integrations without coupling core interview state to one vendor.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record VoiceCharacteristics(
            String toneDescription,
            String previewSampleText,
            String defaultVoiceProvider,
            Map<String, String> providerVoices,
            double pitch
    ) {
        public String resolveVoiceForProvider(String providerKey, String fallbackVoice) {
            if (providerVoices != null && providerKey != null) {
                String matched = providerVoices.get(providerKey);
                if (matched != null && !matched.isBlank()) {
                    return matched.trim();
                }
            }
            return fallbackVoice;
        }
    }

    /**
     * Structured spoken templates owned per personality so fallback/local coaching
     * reflects the chosen personality authentically without duplicating prompt logic.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CoachingPhrasing(
            String openingPrefix,
            String openingSuffix,
            String shortAnswerPrompt,
            String ackWithTopicPrefix,
            String ackGeneral,
            String followUpQuestionPrefix,
            String followUpQuestionSuffix,
            String wrapUpWithTopicPrefix,
            String wrapUpGeneral,
            String wrapUpCallToAction,
            String debriefIntroPrefix
    ) {
    }
}
