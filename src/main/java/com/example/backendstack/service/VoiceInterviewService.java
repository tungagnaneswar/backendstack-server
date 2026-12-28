package com.example.backendstack.service;

import com.example.backendstack.dto.InterviewerPersonalityDtos.InterviewerPersonalityPublicDto;
import com.example.backendstack.dto.InterviewerPersonalityDtos.PersonalityCatalogResponse;
import com.example.backendstack.dto.InterviewerPersonalityDtos.StartVoiceSessionRequest;
import com.example.backendstack.dto.InterviewerPersonalityDtos.VoiceSessionStateResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.CreateRealtimeSessionRequest;
import com.example.backendstack.dto.VoiceInterviewDtos.RealtimeSessionResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.TranscribeResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceEvaluateRequest;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceEvaluateResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceFollowUpRequest;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceFollowUpResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceStatusResponse;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.util.RateLimiterUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Facade coordinating Voice AI Interview endpoints across the separated subsystems:
 * {@link InterviewerPersonalityRegistry}, {@link InterviewEngineService}, and {@link VoiceEngineService}.
 */
@Service
@RequiredArgsConstructor
public class VoiceInterviewService {

    private final InterviewerPersonalityRegistry personalityRegistry;
    private final InterviewEngineService interviewEngine;
    private final VoiceEngineService voiceEngine;
    private final RateLimiterUtil rateLimiter;

    public VoiceStatusResponse getStatus() {
        return interviewEngine.getVoiceStatus();
    }

    public PersonalityCatalogResponse getPersonalities() {
        return personalityRegistry.getPublicCatalog();
    }

    public InterviewerPersonalityPublicDto getPersonalityById(String id) {
        return personalityRegistry.toPublicDto(personalityRegistry.requireById(id));
    }

    public VoiceSessionStateResponse startSession(StartVoiceSessionRequest request, String clientIp) {
        return interviewEngine.startSession(request, clientIp);
    }

    public VoiceSessionStateResponse getSessionState(String sessionId) {
        return interviewEngine.getSessionState(sessionId);
    }

    public RealtimeSessionResponse createRealtimeSession(CreateRealtimeSessionRequest request, String clientIp) {
        return interviewEngine.createRealtimeSession(request, clientIp);
    }

    public VoiceFollowUpResponse followUp(VoiceFollowUpRequest request, String clientIp) {
        return interviewEngine.followUp(request, clientIp);
    }

    public VoiceEvaluateResponse evaluate(VoiceEvaluateRequest request, String clientIp) {
        return interviewEngine.evaluate(request, clientIp);
    }

    public TranscribeResponse transcribe(byte[] audioBytes, String filename, String clientIp) {
        if (rateLimiter.isLimited("voice-transcribe", clientIp, Duration.ofMinutes(1), 20)) {
            throw ApiException.tooManyRequests("Too many transcription requests.");
        }
        if (audioBytes == null || audioBytes.length == 0) {
            throw ApiException.badRequest("Audio recording is empty.");
        }
        if (audioBytes.length > 4 * 1024 * 1024) {
            throw ApiException.badRequest("Audio recording exceeds 4 MB limit.");
        }
        return voiceEngine.transcribeAudio(audioBytes, filename);
    }
}
