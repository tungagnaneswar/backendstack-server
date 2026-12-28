package com.example.backendstack.service;

import com.example.backendstack.dto.InterviewerPersonality;
import com.example.backendstack.dto.VoiceInterviewDtos.TranscribeResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Voice engine abstraction responsible for provider-agnostic voice resolution,
 * Realtime WebRTC audio session minting, speaking cadence mapping, and speech transcription.
 * Compatible with OpenAI Realtime, browser Web SpeechSynthesis, and future external voice providers.
 */
@Service
@RequiredArgsConstructor
public class VoiceEngineService {

    public static final List<String> ALLOWED_OPENAI_VOICES = List.of(
            "verse", "echo", "ash", "cedar", "ballad", "coral", "marin", "alloy", "sage", "shimmer"
    );

    private final OpenAiClientService openAi;

    public boolean isRealtimeEnabled() {
        return openAi.isConfigured();
    }

    public String getRealtimeModel() {
        return openAi.isConfigured() ? "gpt-realtime-2.1" : "adaptive-coach";
    }

    public List<String> getAvailableVoices() {
        return ALLOWED_OPENAI_VOICES;
    }

    /**
     * Resolves an OpenAI voice for the given personality, permitting explicit user override
     * within the allowlisted voice set while defaulting to the personality's configured voice.
     */
    public String resolveOpenAiVoice(InterviewerPersonality personality, String requestedVoice) {
        if (requestedVoice != null && ALLOWED_OPENAI_VOICES.contains(requestedVoice.trim())) {
            return requestedVoice.trim();
        }
        String configured = personality.voiceCharacteristics() != null
                ? personality.voiceCharacteristics().resolveVoiceForProvider("openai", "verse")
                : "verse";
        return ALLOWED_OPENAI_VOICES.contains(configured) ? configured : "verse";
    }

    public OpenAiClientService.EphemeralSessionResult openRealtimeVoiceSession(
            InterviewerPersonality personality,
            String instructions,
            String voiceOverride
    ) {
        String resolvedVoice = resolveOpenAiVoice(personality, voiceOverride);
        return openAi.createRealtimeClientSecret(instructions, resolvedVoice);
    }

    public TranscribeResponse transcribeAudio(byte[] audioBytes, String originalFilename) {
        String text = openAi.transcribeAudio(audioBytes, originalFilename);
        return new TranscribeResponse(text, "openai");
    }
}
