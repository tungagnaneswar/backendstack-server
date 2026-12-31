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
import com.example.backendstack.repository.AdaptiveInterviewRepository;
import com.example.backendstack.repository.AdaptiveInterviewRepository.Plan;
import com.example.backendstack.dto.VoiceInterviewDtos.Reference;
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
    private final AdaptiveInterviewRepository adaptive;

    public Optional<AdaptiveInterviewRepository.Recommendation> recommendation() {
        UUID user = currentAuthenticatedUserId();
        return user == null ? Optional.empty() : adaptive.recommend(user);
    }

    public void rate(UUID session, String rating) {
        UUID user = currentAuthenticatedUserId();
        if (user == null) throw ApiException.unauthorized("Sign in to rate a round.");
        if (rating == null || !List.of("helpful","too_easy","too_hard","incorrect","audio").contains(rating))
            throw ApiException.badRequest("Choose a feedback option.");
        if (!adaptive.ready() || !adaptive.rate(session,user,rating))
            throw ApiException.conflict("No unrated round available.");
    }

    private ActiveSession requireRound(String id) {
        if (id == null || id.isBlank()) return null;
        UUID uuid = ValidationUtil.parseUuid(id);
        ActiveSession session = uuid == null ? null : activeSessions.get(uuid);
        if (session == null || session.startedAt().plus(Duration.ofHours(2)).isBefore(Instant.now()))
            throw ApiException.notFound("Interview expired. Start a new round.");
        if (!java.util.Objects.equals(session.ownerUserId(), currentAuthenticatedUserId()))
            throw ApiException.forbidden("You cannot access another user's interview session.");
        return session;
    }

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

        Plan plan = null;
        if (rubric != null) {
            try {
                plan = adaptive.plan(questionUuid,userId,question).orElse(null);
            } catch (org.springframework.dao.DataAccessException ex) {
                log.warn("Voice retrieval unavailable: {}", ex.getClass().getSimpleName());
            }
        }
        if (plan != null && Boolean.TRUE.equals(request.adaptive()) && !"Foundation".equals(plan.level())) {
            question = plan.scenario();
        }
        ActiveSession active = new ActiveSession(
                sessionId,
                userId,
                personality.id(),
                resolvedVoice,
                questionUuid,
                rubric,
                plan,
                category,
                question,
                mode,
                now
        );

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

        activeSessions.put(sessionId, active);
        return state(active, persisted);
    }

    public VoiceSessionStateResponse getSessionState(String rawSessionId) {
        ActiveSession active = requireRound(rawSessionId);
        if (active == null) throw ApiException.badRequest("Valid sessionId is required.");
        return state(active, active.ownerUserId() != null && sessionRepository.findSessionPersonalityId(active.id()).isPresent());
    }

    private VoiceSessionStateResponse state(ActiveSession active, boolean persisted) {
        InterviewerPersonality personality = personalityRegistry.resolveOrDefault(active.personalityId());
        Plan plan = active.plan();
        return new VoiceSessionStateResponse(
                active.id().toString(), personalityRegistry.toPublicDto(personality), active.resolvedVoice(),
                promptComposer.buildOpeningGreeting(personality, active.category(), active.question()),
                active.mode(), true, persisted, active.startedAt(), active.question(),
                plan == null ? "Core" : plan.level(), plan == null ? "" : plan.hint());
    }

    public RealtimeSessionResponse createRealtimeSession(CreateRealtimeSessionRequest request, String clientIp) {
        if (rateLimiter.isLimited("voice-session", clientIp, Duration.ofMinutes(1), 6)) {
            throw ApiException.tooManyRequests("Too many voice session requests. Please wait a minute.");
        }

        String question = cleanRequired(request != null ? request.question() : null, "Interview question is required.", 2000);
        String category = ValidationUtil.cleanPromptText(request != null ? request.category() : null, "Backend Engineering", 80);
        List<String> keyPoints = sanitizeList(request != null ? request.expectedKeyPoints() : null, 12);

        UUID sessionUuid = ValidationUtil.parseUuid(request.sessionId());
        String requestedPersonality = request != null
                ? firstNonBlank(request.personalityId(), request.persona())
                : null;

        String requestedVoice = request != null ? request.voice() : null;
        ActiveSession locked = requireRound(request.sessionId());
        InterviewerPersonality personality = personalityRegistry.resolveOrDefault(locked == null ? requestedPersonality : locked.personalityId());
        if (locked != null && locked.rubric() != null) {
            question = locked.question();
            category = locked.category();
            keyPoints = locked.rubric().points();
        }
        String effectiveVoice = locked != null
                ? locked.resolvedVoice()
                : requestedVoice;

        String instructions = promptComposer.composeRealtimeInstructions(personality, question, category, keyPoints)
                + (locked == null || locked.plan() == null ? "" : locked.plan().context());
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

        String requestedPersonality = request != null
                ? firstNonBlank(request.personalityId(), request.persona())
                : null;

        ActiveSession active = requireRound(request.sessionId());
        InterviewerPersonality personality = personalityRegistry.resolveOrDefault(active == null ? requestedPersonality : active.personalityId());
        Plan plan = active == null ? null : active.plan();
        if (active != null && active.rubric() != null) {
            question = active.question();
            category = active.category();
            expectedPoints = active.rubric().points();
        }
        var coverage = evaluationEngine.analyzeCoverage(candidateText, expectedPoints, "");
        int candidateTurns = (int) conversation.stream().filter(t -> "candidate".equalsIgnoreCase(t.role())).count();
        String last = conversation.stream().filter(t -> t.role().equals("candidate"))
                .reduce((a,b) -> b).orElseThrow().text();
        boolean enoughTurns = candidateTurns >= 3 || last.matches("(?i)(?:please )?(?:finish|stop|end interview|pass|i pass)[.!]?");
        if (enoughTurns) {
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
                    false,
                    conversation
            ) + (plan == null ? "" : plan.context());
            Optional<InterviewLlmOrchestrator.JsonResult> aiResult = llmOrchestrator.generateJson(sysPrompt, userPrompt);
            if (aiResult.isPresent()) {
                JsonNode node = aiResult.get().json();
                String reply = node.path("replyText").asText("").trim();
                if (!reply.isBlank() && reply.length() <= 420 && node.path("shouldFollowUp").isBoolean()
                        && reply.chars().filter(c -> c == '?').count() == (node.path("shouldFollowUp").asBoolean() ? 1 : 0)
                        && conversation.stream().noneMatch(t -> t.text().equalsIgnoreCase(reply))) {
                    boolean followUp = node.path("shouldFollowUp").asBoolean();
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

        if (plan != null) {
            boolean simplify = evaluationEngine.countWords(last) < 10 || plan.level().equals("Foundation")
                    || coverage.coveredPoints().isEmpty() && !plan.level().equals("Stretch");
            String probe = simplify ? plan.foundation() : plan.challenge();
            if (conversation.stream().map(VoiceTurnDto::text).toList().contains(probe)) {
                probe = simplify ? plan.challenge() : plan.foundation();
            }
            return new VoiceFollowUpResponse(true,probe,plan.hint(),coverage.coveredPoints(),
                    coverage.missingPoints(),"rubric-nlp",personality.id());
        }
        return promptComposer.buildDeterministicFollowUp(personality,coverage.coveredPoints(),
                coverage.missingPoints(),evaluationEngine.countWords(candidateText),false);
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
        ActiveSession active = requireRound(request.sessionId());
        InterviewerPersonality sessionPersonality = personalityRegistry.resolveOrDefault(
                active == null ? request.personalityId() : active.personalityId());
        Plan plan = active == null ? null : active.plan();
        VoiceRubric rubric = active == null ? null : active.rubric();
        UUID questionId = ValidationUtil.parseUuid(request.questionId());
        if (rubric == null && questionId != null) rubric = publishedRubric(questionId);
        if (rubric != null) {
            question = active == null ? rubric.question() : active.question();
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
                durationSec,
                plan == null ? "" : plan.gradingNotes()
        ));

        UUID userId = currentAuthenticatedUserId();
        boolean saved = false;
        if (userId != null && sessionUuid != null && SessionContext.current() != null) {
            try {
                saved = plan != null
                        ? adaptive.complete(sessionUuid,userId,plan,question,transcript,conversation,rawScorecard)
                        : sessionRepository.saveCompletedTurn(
                        userId,
                        sessionUuid,
                        question,
                        transcript,
                        rawScorecard.overallScore(),
                        rawScorecard.detailedSummary(),
                        rawScorecard.engine().equals("rubric-nlp") ? "fallback" : "ai"
                );
            } catch (Exception ex) {
                log.warn("Skipped turn persistence for session {}: {}", sessionUuid, ex.getClass().getSimpleName());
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
                rawScorecard.application(), rawScorecard.reasoning(), rawScorecard.evidence(),
                plan == null ? List.of() : plan.sources().stream()
                        .map(src -> new Reference(src.title(),src.url())).distinct().toList(),
                saved,
                rawScorecard.engine(),
                sessionPersonality.id()
        );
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
            Plan plan,
            String category,
            String question,
            String mode,
            Instant startedAt
    ) {
    }
}
