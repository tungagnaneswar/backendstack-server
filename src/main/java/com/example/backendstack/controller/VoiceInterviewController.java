package com.example.backendstack.controller;

import com.example.backendstack.dto.ApiResponse;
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
import com.example.backendstack.service.VoiceInterviewService;
import com.example.backendstack.service.InterviewEngineService;
import com.example.backendstack.repository.AdaptiveInterviewRepository.Recommendation;
import com.example.backendstack.dto.VoiceInterviewDtos.Rating;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * ChatGPT-style Voice AI Interview endpoints ({@code /api/interview/voice/*}).
 */
@RestController
@RequestMapping("/api/interview/voice")
@RequiredArgsConstructor
public class VoiceInterviewController {

    private final VoiceInterviewService voiceInterviewService;

    private final InterviewEngineService engine;

    @GetMapping("/recommendation")
    public ApiResponse.SuccessPayload<Recommendation> recommendation() {
        return ApiResponse.ok(engine.recommendation().orElse(null));
    }

    @PostMapping("/sessions/{id}/feedback")
    public ApiResponse.SuccessPayload<Boolean> feedback(@PathVariable UUID id, @RequestBody Rating request) {
        engine.rate(id, request.rating());
        return ApiResponse.ok(true);
    }

    @GetMapping("/status")
    public ApiResponse.SuccessPayload<VoiceStatusResponse> status() {
        return ApiResponse.ok(voiceInterviewService.getStatus());
    }

    @GetMapping("/personalities")
    public ApiResponse.SuccessPayload<PersonalityCatalogResponse> personalities() {
        return ApiResponse.ok(voiceInterviewService.getPersonalities());
    }

    @GetMapping("/personalities/{id}")
    public ApiResponse.SuccessPayload<InterviewerPersonalityPublicDto> personality(@PathVariable String id) {
        return ApiResponse.ok(voiceInterviewService.getPersonalityById(id));
    }

    @PostMapping("/sessions")
    public ApiResponse.SuccessPayload<VoiceSessionStateResponse> startSession(
            @RequestBody(required = false) StartVoiceSessionRequest request,
            HttpServletRequest httpRequest
    ) {
        return ApiResponse.ok(voiceInterviewService.startSession(request, httpRequest.getRemoteAddr()));
    }

    @GetMapping("/sessions/{id}")
    public ApiResponse.SuccessPayload<VoiceSessionStateResponse> getSession(@PathVariable String id) {
        return ApiResponse.ok(voiceInterviewService.getSessionState(id));
    }

    @PostMapping("/session")
    public ApiResponse.SuccessPayload<RealtimeSessionResponse> createSession(
            @RequestBody(required = false) CreateRealtimeSessionRequest request,
            HttpServletRequest httpRequest
    ) {
        return ApiResponse.ok(voiceInterviewService.createRealtimeSession(request, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/follow-up")
    public ApiResponse.SuccessPayload<VoiceFollowUpResponse> followUp(
            @RequestBody(required = false) VoiceFollowUpRequest request,
            HttpServletRequest httpRequest
    ) {
        return ApiResponse.ok(voiceInterviewService.followUp(request, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/evaluate")
    public ApiResponse.SuccessPayload<VoiceEvaluateResponse> evaluate(
            @RequestBody(required = false) VoiceEvaluateRequest request,
            HttpServletRequest httpRequest
    ) {
        return ApiResponse.ok(voiceInterviewService.evaluate(request, httpRequest.getRemoteAddr()));
    }

    @PostMapping(value = "/transcribe", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse.SuccessPayload<TranscribeResponse> transcribe(
            @RequestParam("file") MultipartFile file,
            HttpServletRequest httpRequest
    ) {
        try {
            return ApiResponse.ok(voiceInterviewService.transcribe(
                    file != null ? file.getBytes() : new byte[0],
                    file != null ? file.getOriginalFilename() : "audio.webm",
                    httpRequest.getRemoteAddr()
            ));
        } catch (IOException ex) {
            throw ApiException.badRequest("Unable to read uploaded audio.");
        }
    }
}
