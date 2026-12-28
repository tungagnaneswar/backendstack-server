package com.example.backendstack.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.backendstack.dto.AiDtos.ResumeSuggestRequest;
import com.example.backendstack.dto.AiDtos.ResumeSuggestResponse;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.util.RateLimiterUtil;
import com.example.backendstack.util.ValidationUtil;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Business logic for Gemini-powered resume writing suggestions.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ResumeService {
    private static final Pattern ARRAY_RX = Pattern.compile("\\[[\\s\\S]*\\]");

    private final GeminiClientService gemini;
    private final RateLimiterUtil rateLimiter;
    private final ObjectMapper objectMapper;

    public ResumeSuggestResponse suggest(ResumeSuggestRequest request, String clientIp) {
        if (rateLimiter.isLimited("resume", clientIp, Duration.ofMinutes(1), 20)) {
            throw ApiException.tooManyRequests("Too many requests. Please try again in a minute.");
        }
        if (request.type() == null || request.type().isEmpty()) {
            throw ApiException.badRequest("Missing 'type' field");
        }
        if (!gemini.isConfigured()) {
            throw ApiException.serviceUnavailable("AI service not configured");
        }

        String prompt = buildPrompt(request);
        if (prompt == null) {
            throw ApiException.badRequest("Unknown suggestion type");
        }

        String text;
        try {
            text = gemini.generateJsonText(prompt);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Gemini resume API error: {}", ex.getClass().getSimpleName());
            throw ApiException.serviceUnavailable("AI service temporarily unavailable");
        }

        if (text.isBlank()) {
            throw ApiException.serviceUnavailable("Empty AI response");
        }

        List<String> suggestions = parseSuggestions(text);
        if (suggestions == null) {
            throw ApiException.serviceUnavailable("Could not parse AI response");
        }
        return new ResumeSuggestResponse(suggestions);
    }

    private String buildPrompt(ResumeSuggestRequest request) {
        String role = ValidationUtil.cleanPromptText(request.role(), "software developer", 100);
        String company = ValidationUtil.cleanPromptText(request.company(), "a tech company", 100);
        String field = ValidationUtil.cleanPromptText(request.field(), "Computer Science", 100);
        String tone = ValidationUtil.cleanPromptText(request.tone(), "professional", 40);
        String currentText = ValidationUtil.cleanPromptText(request.currentText(), "", 1000);
        String skillsText = String.join(", ", cleanSkills(request.skills()));

        return switch (request.type()) {
            case "summary" -> String.format(
                    "Generate 3 professional resume summaries for a %s with skills in %s. Tone: %s. "
                            + "Each summary should be 2-4 sentences (40-80 words), use strong action verbs, and highlight key competencies. "
                            + "Return ONLY a JSON array of 3 strings, no markdown or explanation.",
                    role, skillsText.isEmpty() ? "web development" : skillsText, tone);
            case "bullet" -> String.format(
                    "Generate 5 strong resume bullet points for a %s at %s. Each bullet should: start with a past-tense action verb, "
                            + "include quantifiable metrics where possible, be specific and impactful. "
                            + "Return ONLY a JSON array of 5 strings, no markdown or explanation.",
                    role, company);
            case "skills" -> String.format(
                    "Given these existing skills: [%s], suggest 8 complementary skills that would strengthen a developer resume. "
                            + "Focus on related technologies, tools, and frameworks. Return ONLY a JSON array of 8 skill name strings, no markdown or explanation.",
                    skillsText);
            case "project-description" -> String.format(
                    "Write 3 compelling project descriptions (2-3 sentences each) for a project using %s. %s"
                            + "Include technical details and impact metrics. Return ONLY a JSON array of 3 strings, no markdown or explanation.",
                    skillsText.isEmpty() ? "modern web technologies" : skillsText,
                    currentText.isEmpty() ? "" : "Current description: \"" + currentText + "\". Improve it. ");
            case "coursework" -> String.format(
                    "Suggest 10 relevant coursework items for a student studying %s. "
                            + "Focus on courses most valued by tech employers. Return ONLY a JSON array of 10 course name strings, no markdown or explanation.",
                    field);
            default -> null;
        };
    }

    private List<String> parseSuggestions(String text) {
        try {
            List<String> list = objectMapper.readValue(text, new TypeReference<>() {});
            return list.stream().filter(s -> s != null && !s.trim().isEmpty()).toList();
        } catch (Exception ignored) {
            Matcher matcher = ARRAY_RX.matcher(text);
            if (!matcher.find()) {
                return null;
            }
            try {
                List<String> list = objectMapper.readValue(matcher.group(), new TypeReference<>() {});
                return list.stream().filter(s -> s != null && !s.trim().isEmpty()).toList();
            } catch (Exception ex) {
                return null;
            }
        }
    }

    private static List<String> cleanSkills(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream()
                .filter(item -> item != null && !item.trim().isEmpty())
                .limit(30)
                .map(item -> {
                    String s = item.replaceAll("[\\r\\n\\0]+", " ").trim();
                    return s.length() > 60 ? s.substring(0, 60) : s;
                })
                .toList();
    }
}
