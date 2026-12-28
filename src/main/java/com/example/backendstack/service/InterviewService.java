package com.example.backendstack.service;

import com.example.backendstack.dto.AiDtos.EvaluateAnswerRequest;
import com.example.backendstack.dto.AiDtos.EvaluateAnswerResponse;
import com.example.backendstack.dto.AiDtos.FallbackEvaluation;
import com.example.backendstack.dto.AiDtos.GenerateQuestionsRequest;
import com.example.backendstack.dto.AiDtos.GenerateQuestionsResponse;
import com.example.backendstack.dto.InterviewerPersonality;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.util.RateLimiterUtil;
import com.example.backendstack.util.ValidationUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Business logic for text-based interview question generation (personality-aware via
 * {@link InterviewPromptComposer}) and strictly neutral answer evaluation.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class InterviewService {
    private static final Pattern ARRAY_RX = Pattern.compile("\\[[\\s\\S]*\\]");

    private final InterviewerPersonalityRegistry personalityRegistry;
    private final InterviewPromptComposer promptComposer;
    private final InterviewLlmOrchestrator llmOrchestrator;
    private final RateLimiterUtil rateLimiter;
    private final ObjectMapper objectMapper;

    public GenerateQuestionsResponse generateQuestions(GenerateQuestionsRequest request, String clientIp) {
        if (rateLimiter.isLimited("interview", clientIp, Duration.ofMinutes(1), 20)) {
            throw ApiException.tooManyRequests("Too many requests. Please try again in a minute.");
        }
        if (!llmOrchestrator.isGeminiConfigured()) {
            throw ApiException.serviceUnavailable("AI service not configured");
        }

        InterviewerPersonality personality = personalityRegistry.resolveOrDefault(request.personalityId());
        String role = ValidationUtil.cleanPromptText(request.role(), "software engineer", 100);
        String industry = ValidationUtil.cleanPromptText(request.industry(), "technology", 100);
        String difficulty = ValidationUtil.cleanPromptText(request.difficulty(), "mid-level", 40);
        int count = (request.count() != null && request.count() >= 1 && request.count() <= 10) ? request.count() : 5;

        String prompt = promptComposer.composeQuestionGenerationPrompt(personality, role, industry, difficulty, count);

        String text;
        try {
            text = llmOrchestrator.generateWithGemini(prompt).orElse("");
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Gemini interview generation fallback triggered: {}", ex.getClass().getSimpleName());
            String safeRole = ValidationUtil.cleanPromptText(request.role(), "Software Engineer", 80);
            String safeIndustry = ValidationUtil.cleanPromptText(request.industry(), "Technology", 80);
            return new GenerateQuestionsResponse(List.of(
                    "Can you explain a time you had to overcome a technical challenge as a " + safeRole + "?",
                    "How do you keep up with industry trends in " + safeIndustry + "?",
                    "Describe a project where you had to lead a team or take initiative."
            ), personality.id());
        }

        if (text.isBlank()) {
            throw ApiException.serviceUnavailable("Empty AI response");
        }
        List<String> questions = parseStringList(text);
        if (questions == null) {
            throw ApiException.serviceUnavailable("Could not parse AI response");
        }
        return new GenerateQuestionsResponse(questions, personality.id());
    }

    /**
     * Neutral text-answer evaluator deliberately independent of interviewer personality.
     */
    public EvaluateAnswerResponse evaluateAnswer(EvaluateAnswerRequest request, String clientIp) {
        if (rateLimiter.isLimited("interview", clientIp, Duration.ofMinutes(1), 20)) {
            throw ApiException.tooManyRequests("Too many requests. Please try again in a minute.");
        }
        String question = request.question();
        String answer = request.answer();
        if (question == null || question.trim().isEmpty() || answer == null || answer.trim().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Both 'question' and 'answer' are required.");
        }
        if (question.length() > 2000 || answer.length() > 12000) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Question or answer exceeds allowed length.");
        }
        if (!llmOrchestrator.isGeminiConfigured()) {
            throw ApiException.serviceUnavailable("AI service not configured");
        }

        String role = ValidationUtil.cleanPromptText(request.role(), "professional", 100);
        String prompt = String.format(
                "Act as an objective technical evaluator for a %s role.\n"
                        + "The user was asked this question: \"%s\"\n"
                        + "The user provided this answer: \"%s\"\n\n"
                        + "Provide fair, accurate feedback. Return ONLY a JSON object with two fields:\n"
                        + "- \"score\": a number from 1 to 10 evaluating technical substance.\n"
                        + "- \"feedback\": a short paragraph (2-4 sentences) explaining what was good and how to improve.\n"
                        + "Do not include markdown formatting or explanations.",
                role, question.trim(), answer.trim()
        );

        String text;
        try {
            text = llmOrchestrator.generateWithGemini(prompt).orElse("");
        } catch (Exception ex) {
            log.warn("Gemini answer evaluation fallback triggered: {}", ex.getClass().getSimpleName());
            return new EvaluateAnswerResponse(new FallbackEvaluation(
                    7,
                    "This is a solid start! You mentioned relevant points, but try to structure your answer using the STAR method (Situation, Task, Action, Result) to provide more concrete evidence of your impact."
            ));
        }

        if (text.isBlank()) {
            throw ApiException.serviceUnavailable("Empty AI response");
        }
        var jsonNode = llmOrchestrator.parseJsonObject(text);
        if (jsonNode == null) {
            throw ApiException.serviceUnavailable("Could not parse AI response");
        }
        Map<String, Object> evaluation = objectMapper.convertValue(jsonNode, new TypeReference<>() {});
        return new EvaluateAnswerResponse(evaluation);
    }

    private List<String> parseStringList(String text) {
        try {
            List<String> parsed = objectMapper.readValue(text, new TypeReference<>() {});
            return parsed.stream().filter(s -> s != null && !s.trim().isEmpty()).toList();
        } catch (Exception ignored) {
            Matcher matcher = ARRAY_RX.matcher(text);
            if (!matcher.find()) {
                return null;
            }
            try {
                List<String> parsed = objectMapper.readValue(matcher.group(), new TypeReference<>() {});
                return parsed.stream().filter(s -> s != null && !s.trim().isEmpty()).toList();
            } catch (Exception ex) {
                return null;
            }
        }
    }
}
