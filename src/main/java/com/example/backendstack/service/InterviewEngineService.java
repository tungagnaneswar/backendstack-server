package com.example.backendstack.service;

import com.example.backendstack.dto.InterviewerPersonality;
import com.example.backendstack.dto.InterviewerPersonalityDtos.StartVoiceSessionRequest;
import com.example.backendstack.dto.InterviewerPersonalityDtos.VoiceSessionStateResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.CreateRealtimeSessionRequest;
import com.example.backendstack.dto.VoiceInterviewDtos.RealtimeSessionResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceEvaluateRequest;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceEvaluateResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceFollowUpRequest;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceFollowUpResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceStatusResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceTurnDto;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.repository.InterviewSessionRepository;
import com.example.backendstack.repository.CatalogRepository;
import com.example.backendstack.repository.CatalogRepository.VoiceRubric;
import com.example.backendstack.security.SessionContext;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.util.RateLimiterUtil;
import com.example.backendstack.util.ValidationUtil;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Core Interview Engine controlling session lifecycle, immutable personality locking per session,
 * adaptive turn orchestration, and unbiased handoff to {@link InterviewEvaluationEngine}.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class InterviewEngineService {

    private static final int MAX_ACTIVE_SESSIONS = 1000;

    private final InterviewerPersonalityRegistry personalityRegistry;
    private final InterviewPromptComposer promptComposer;
    private final InterviewLlmOrchestrator llmOrchestrator;
    private final VoiceEngineService voiceEngine;
    private final InterviewEvaluationEngine evaluationEngine;
    private final InterviewSessionRepository sessionRepository;
    private final CatalogRepository catalog;

    private VoiceRubric publishedRubric(UUID questionId) {
        return catalog.findVoiceRubric(questionId)
                .orElseThrow(() -> ApiException.notFound("This interview question is no longer available."));
    }
    private final RateLimiterUtil rateLimiter;

    private final Map<UUID, ActiveSession> activeSessions = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, ActiveSession> eldest) {
                    return size() > MAX_ACTIVE_SESSIONS;
                }
            }
    );

    public VoiceStatusResponse getVoiceStatus() {
        boolean realtimeEnabled = voiceEngine.isRealtimeEnabled();
        boolean aiEvaluationEnabled = realtimeEnabled || llmOrchestrator.isGeminiConfigured();
        String mode = realtimeEnabled ? "openai-realtime"
                : (llmOrchestrator.isGeminiConfigured() ? "gemini-coach" : "hybrid-local-coach");
        var catalog = personalityRegistry.getPublicCatalog();
        return new VoiceStatusResponse(
                realtimeEnabled,
                aiEvaluationEnabled,
                mode,
                voiceEngine.getRealtimeModel(),
                voiceEngine.getAvailableVoices(),
                catalog.defaultPersonalityId(),
                catalog.personalities()
        );
    }

    /**
     * Starts a voice interview session and permanently locks the selected {@link InterviewerPersonality}
     * for every subsequent turn, Realtime WebRTC connection, and save within that session.
     */
    public VoiceSessionStateResponse startSession(StartVoiceSessionRequest request, String clientIp) {
        if (rateLimiter.isLimited("voice-session-start", clientIp, Duration.ofMinutes(1), 20)) {
            throw ApiException.tooManyRequests("Too many interview session starts. Please wait a moment.");
        }

        String question = cleanRequired(request != null ? request.question() : null, "Interview question is required.", 2000);
        String category = ValidationUtil.cleanPromptText(request != null ? request.category() : null, "Backend Engineering", 80);
        InterviewerPersonality personality = personalityRegistry.resolveOrDefault(
                request != null ? request.personalityId() : null
        );
        String resolvedVoice = voiceEngine.resolveOpenAiVoice(
                personality,
                request != null ? request.voiceOverride() : null
        );
        String mode = request != null && "realtime".equalsIgnoreCase(request.mode()) ? "realtime" : "guided";
        UUID questionUuid = ValidationUtil.parseUuid(request != null ? request.questionId() : null);

        VoiceRubric rubric = questionUuid == null ? null : publishedRubric(questionUuid);
        if (rubric != null) {
            question = rubric.question();
            category = rubric.category();
        }
        UUID sessionId = UUID.randomUUID();
        Instant now = Instant.now();
        UUID userId = currentAuthenticatedUserId();

        ActiveSession active = new ActiveSession(
                sessionId,
                userId,
                personality.id(),
                resolvedVoice,
                questionUuid,
                rubric,
                category,
                question,
                mode,
                now
        );
        activeSessions.put(sessionId, active);

        boolean persisted = false;
        if (userId != null && SessionContext.current() != null) {
            try {
                persisted = sessionRepository.insertStartedSession(
                        userId,
                        sessionId,
                        questionUuid,
                        category,
                        "voice",
                        personality,
                        resolvedVoice
                );
            } catch (Exception ex) {
                log.warn("Unable to persist started voice session {}: {}", sessionId, ex.getClass().getSimpleName());
            }
        }

        String greeting = promptComposer.buildOpeningGreeting(personality, category, question);
        return new VoiceSessionStateResponse(
                sessionId.toString(),
                personalityRegistry.toPublicDto(personality),
                resolvedVoice,
                greeting,
                mode,
                true,
                persisted,
                now
        );
    }

    public VoiceSessionStateResponse getSessionState(String rawSessionId) {
        UUID sessionId = ValidationUtil.parseUuid(rawSessionId);
        if (sessionId == null) {
            throw ApiException.badRequest("Valid sessionId is required.");
        }
        ActiveSession active = activeSessions.get(sessionId);
        if (active == null) {
            throw ApiException.notFound("Interview session not found or expired.");
        }
        UUID userId = currentAuthenticatedUserId();
        if (active.ownerUserId() != null && (userId == null || !active.ownerUserId().equals(userId))) {
            throw ApiException.forbidden("You cannot access another user's interview session.");
        }

        InterviewerPersonality personality = personalityRegistry.resolveOrDefault(active.personalityId());
        return new VoiceSessionStateResponse(
                active.id().toString(),
                personalityRegistry.toPublicDto(personality),
                active.resolvedVoice(),
                promptComposer.buildOpeningGreeting(personality, active.category(), active.question()),
                active.mode(),
                true,
                active.ownerUserId() != null,
                active.startedAt()
        );
    }

    public RealtimeSessionResponse createRealtimeSession(CreateRealtimeSessionRequest request, String clientIp) {
        if (rateLimiter.isLimited("voice-session", clientIp, Duration.ofMinutes(1), 6)) {
            throw ApiException.tooManyRequests("Too many voice session requests. Please wait a minute.");
        }

        String question = cleanRequired(request != null ? request.question() : null, "Interview question is required.", 2000);
        String category = ValidationUtil.cleanPromptText(request != null ? request.category() : null, "Backend Engineering", 80);
        List<String> keyPoints = sanitizeList(request != null ? request.expectedKeyPoints() : null, 12);

        UUID sessionUuid = ValidationUtil.parseUuid(request != null ? request.sessionId() : null);
        String requestedPersonality = request != null
                ? firstNonBlank(request.personalityId(), request.persona())
                : null;
        InterviewerPersonality personality = resolveSessionPersonality(sessionUuid, requestedPersonality);

        String requestedVoice = request != null ? request.voice() : null;
        ActiveSession locked = sessionUuid != null ? activeSessions.get(sessionUuid) : null;
        if (locked != null && locked.rubric() != null) {
            question = locked.question();
            category = locked.category();
            keyPoints = locked.rubric().points();
        }
        String effectiveVoice = (requestedVoice == null || requestedVoice.isBlank()) && locked != null
                ? locked.resolvedVoice()
                : requestedVoice;

        String instructions = promptComposer.composeRealtimeInstructions(personality, question, category, keyPoints);
        OpenAiClientService.EphemeralSessionResult minted = voiceEngine.openRealtimeVoiceSession(
                personality,
                instructions,
                effectiveVoice
        );

        String resolvedVoice = voiceEngine.resolveOpenAiVoice(personality, effectiveVoice);
        return new RealtimeSessionResponse(
                sessionUuid != null ? sessionUuid.toString() : null,
                minted.clientSecret(),
                minted.expiresAt(),
                minted.model(),
                minted.callUrl(),
                resolvedVoice,
                personality.id(),
                instructions
        );
    }

    public VoiceFollowUpResponse followUp(VoiceFollowUpRequest request, String clientIp) {
        if (rateLimiter.isLimited("voice-followup", clientIp, Duration.ofMinutes(1), 30)) {
            throw ApiException.tooManyRequests("Too many requests. Please wait a moment.");
        }

        String question = cleanRequired(request != null ? request.question() : null, "Question is required.", 2000);
        String category = ValidationUtil.cleanPromptText(request != null ? request.category() : null, "Backend Engineering", 80);
        List<String> expectedPoints = sanitizeList(request != null ? request.expectedKeyPoints() : null, 12);
        List<VoiceTurnDto> conversation = sanitizeConversation(request != null ? request.conversation() : null);

        String candidateText = combineCandidateTranscript(conversation, null);
        if (candidateText.isBlank()) {
            throw ApiException.badRequest("Candidate answer text is required.");
        }

        UUID sessionUuid = ValidationUtil.parseUuid(request != null ? request.sessionId() : null);
        String requestedPersonality = request != null
                ? firstNonBlank(request.personalityId(), request.persona())
                : null;
        InterviewerPersonality personality = resolveSessionPersonality(sessionUuid, requestedPersonality);

        ActiveSession active = sessionUuid == null ? null : activeSessions.get(sessionUuid);
        if (active != null && active.rubric() != null) {
            question = active.question();
            category = active.category();
            expectedPoints = active.rubric().points();
        }
        var coverage = evaluationEngine.analyzeCoverage(candidateText, expectedPoints, "");
        int candidateTurns = (int) conversation.stream().filter(t -> "candidate".equalsIgnoreCase(t.role())).count();
        boolean enoughTurns = candidateTurns >= 3 || (!expectedPoints.isEmpty() && coverage.missingPoints().isEmpty());
        if (candidateTurns >= 3) {
            return promptComposer.buildDeterministicFollowUp(personality, coverage.coveredPoints(),
                    coverage.missingPoints(), evaluationEngine.countWords(candidateText), true);
        }

        if (llmOrchestrator.isAnyAiConfigured()) {
            String sysPrompt = promptComposer.composeFollowUpSystemPrompt(personality);
            String userPrompt = promptComposer.composeFollowUpUserPrompt(
                    personality,
                    question,
                    category,
                    expectedPoints,
                    coverage.coveredPoints(),
                    coverage.missingPoints(),
                    enoughTurns,
                    conversation
            );
            Optional<InterviewLlmOrchestrator.JsonResult> aiResult = llmOrchestrator.generateJson(sysPrompt, userPrompt);
            if (aiResult.isPresent()) {
                JsonNode node = aiResult.get().json();
                String reply = node.path("replyText").asText("").trim();
                if (!reply.isBlank()) {
                    boolean followUp = node.path("shouldFollowUp").asBoolean(!enoughTurns);
                    String hint = node.path("coachingHint").asText("");
                    return new VoiceFollowUpResponse(
                            followUp,
                            reply,
                            hint.isBlank() ? InterviewPromptComposer.buildCoachingHint(coverage.missingPoints()) : hint,
                            coverage.coveredPoints(),
                            coverage.missingPoints(),
                            aiResult.get().engine(),
                            personality.id()
                    );
                }
            }
        }

        return promptComposer.buildDeterministicFollowUp(
                personality,
                coverage.coveredPoints(),
                coverage.missingPoints(),
                evaluationEngine.countWords(candidateText),
                enoughTurns
        );
    }

    /**
     * Completes an interview round and delegates scoring to {@link InterviewEvaluationEngine}.
     * Personality is NOT passed to evaluation logic, preserving 100% grading neutrality.
     */
    public VoiceEvaluateResponse evaluate(VoiceEvaluateRequest request, String clientIp) {
        if (rateLimiter.isLimited("voice-evaluate", clientIp, Duration.ofMinutes(1), 25)) {
            throw ApiException.tooManyRequests("Too many evaluation requests. Please wait a moment.");
        }

        String question = cleanRequired(request != null ? request.question() : null, "Question is required.", 2000);
        String category = ValidationUtil.cleanPromptText(request != null ? request.category() : null, "Backend Engineering", 80);
        List<String> expectedPoints = sanitizeList(request != null ? request.expectedKeyPoints() : null, 12);
        String suggestedAnswer = safeTrim(request != null ? request.suggestedAnswer() : null, 8000);
        List<VoiceTurnDto> conversation = sanitizeConversation(request != null ? request.conversation() : null);
        String transcript = combineCandidateTranscript(conversation, request != null ? request.transcript() : null);

        if (transcript.isBlank()) {
            throw ApiException.badRequest("Please speak or enter an answer before evaluating.");
        }
        if (transcript.length() > 20_000) {
            throw ApiException.badRequest("Transcript exceeds maximum allowed length.");
        }

        int durationSec = request != null && request.durationSeconds() != null && request.durationSeconds() > 0
                ? Math.min(request.durationSeconds(), 3600) : 0;

        UUID sessionUuid = ValidationUtil.parseUuid(request.sessionId());
        InterviewerPersonality sessionPersonality = resolveSessionPersonality(sessionUuid, request.personalityId());
        ActiveSession active = sessionUuid == null ? null : activeSessions.get(sessionUuid);
        VoiceRubric rubric = active == null ? null : active.rubric();
        UUID questionId = ValidationUtil.parseUuid(request.questionId());
        if (rubric == null && questionId != null) rubric = publishedRubric(questionId);
        if (rubric != null) {
            question = rubric.question();
            category = rubric.category();
            expectedPoints = rubric.points();
            suggestedAnswer = rubric.answer();
        }

        // Strictly pass ONLY neutral interview data to InterviewEvaluationEngine (no personality)
        VoiceEvaluateResponse rawScorecard = evaluationEngine.evaluateVoice(new InterviewEvaluationEngine.EvaluationCommand(
                question,
                category,
                expectedPoints,
                suggestedAnswer,
                transcript,
                conversation,
                durationSec
        ));


        UUID userId = currentAuthenticatedUserId();
        if (userId != null && sessionUuid != null && SessionContext.current() != null) {
            try {
                sessionRepository.saveCompletedTurn(
                        userId,
                        sessionUuid,
                        question,
                        transcript,
                        rawScorecard.overallScore(),
                        rawScorecard.detailedSummary(),
                        rawScorecard.engine()
                );
            } catch (Exception ex) {
                log.debug("Skipped turn persistence for session {}: {}", sessionUuid, ex.getClass().getSimpleName());
            }
        }

        return new VoiceEvaluateResponse(
                rawScorecard.overallScore(),
                rawScorecard.accuracy(),
                rawScorecard.depth(),
                rawScorecard.clarity(),
                rawScorecard.confidence(),
                rawScorecard.wpm(),
                rawScorecard.fillerCount(),
                rawScorecard.fillerWords(),
                rawScorecard.coveredKeyPoints(),
                rawScorecard.missedKeyPoints(),
                rawScorecard.strengths(),
                rawScorecard.improvements(),
                rawScorecard.detailedSummary(),
                rawScorecard.refinedSampleAnswer(),
                rawScorecard.engine(),
                sessionPersonality.id()
        );
    }

    /**
     * Resolves the immutable personality locked for {@code sessionId} first (memory or PostgreSQL);
     * enforces consistency so mid-session changes cannot alter active interview style.
     */
    private InterviewerPersonality resolveSessionPersonality(UUID sessionId, String requestedPersonalityId) {
        if (sessionId != null) {
            ActiveSession active = activeSessions.get(sessionId);
            if (active != null) {
                return personalityRegistry.resolveOrDefault(active.personalityId());
            }
            if (SessionContext.current() != null) {
                try {
                    Optional<String> persisted = sessionRepository.findSessionPersonalityId(sessionId);
                    if (persisted.isPresent()) {
                        return personalityRegistry.resolveOrDefault(persisted.get());
                    }
                } catch (Exception ex) {
                    log.debug("Session personality lookup skipped: {}", ex.getClass().getSimpleName());
                }
            }
        }
        return personalityRegistry.resolveOrDefault(requestedPersonalityId);
    }

    private static UUID currentAuthenticatedUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal user) {
            return user.id();
        }
        return null;
    }

    private static String firstNonBlank(String primary, String secondary) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        if (secondary != null && !secondary.isBlank()) {
            return secondary;
        }
        return null;
    }

    private static String combineCandidateTranscript(List<VoiceTurnDto> conversation, String fallbackTranscript) {
        StringBuilder sb = new StringBuilder();
        for (VoiceTurnDto turn : conversation) {
            if ("candidate".equalsIgnoreCase(turn.role()) && !turn.text().isBlank()) {
                if (!sb.isEmpty()) sb.append('\n');
                sb.append(turn.text().trim());
            }
        }
        if (!sb.isEmpty()) {
            return sb.toString();
        }
        return fallbackTranscript != null ? fallbackTranscript.trim() : "";
    }

    private static List<VoiceTurnDto> sanitizeConversation(List<VoiceTurnDto> turns) {
        if (turns == null) {
            return List.of();
        }
        if (turns.size() > 100 || turns.stream().filter(java.util.Objects::nonNull)
                .mapToLong(t -> t.text() == null ? 0 : t.text().length()).sum() > 60000) {
            throw ApiException.badRequest("Interview too long. Start a new round.");
        }
        return turns.stream()
                .filter(t -> t != null && t.text() != null && !t.text().isBlank())
                .filter(t -> "candidate".equalsIgnoreCase(t.role()) || "interviewer".equalsIgnoreCase(t.role()))
                .map(t -> new VoiceTurnDto(
                        "interviewer".equalsIgnoreCase(t.role()) ? "interviewer" : "candidate",
                        safeTrim(t.text(), 20001)
                ))
                .toList();
    }

    private static List<String> sanitizeList(List<String> items, int max) {
        if (items == null) {
            return List.of();
        }
        return items.stream()
                .filter(s -> s != null && !s.isBlank())
                .limit(max)
                .map(s -> safeTrim(s, 300))
                .toList();
    }

    private static String cleanRequired(String value, String errorMsg, int maxLen) {
        if (value == null || value.isBlank()) {
            throw ApiException.badRequest(errorMsg);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLen) {
            throw ApiException.badRequest("Input exceeds maximum allowed length.");
        }
        return trimmed;
    }

    private static String safeTrim(String value, int maxLen) {
        if (value == null) return "";
        String t = value.trim();
        return t.length() > maxLen ? t.substring(0, maxLen) : t;
    }

    private record ActiveSession(
            UUID id,
            UUID ownerUserId,
            String personalityId,
            String resolvedVoice,
            UUID questionId,
            VoiceRubric rubric,
            String category,
            String question,
            String mode,
            Instant startedAt
    ) {
    }
}
