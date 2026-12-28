package com.example.backendstack.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LLM orchestration layer decoupling AI provider selection and JSON parsing
 * (OpenAI, Gemini, deterministic fallback) from interview lifecycle, personality config, and evaluation logic.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class InterviewLlmOrchestrator {

    private static final Pattern JSON_OBJECT_RX = Pattern.compile("\\{[\\s\\S]*\\}");

    private final OpenAiClientService openAi;
    private final GeminiClientService gemini;
    private final ObjectMapper objectMapper;

    public boolean isAnyAiConfigured() {
        return openAi.isConfigured() || gemini.isConfigured();
    }

    public boolean isOpenAiConfigured() {
        return openAi.isConfigured();
    }

    public boolean isGeminiConfigured() {
        return gemini.isConfigured();
    }

    /**
     * Requests structured JSON from the best available LLM provider (OpenAI primary, Gemini secondary).
     */
    public Optional<JsonResult> generateJson(String systemPrompt, String userPrompt) {
        if (openAi.isConfigured()) {
            try {
                String raw = openAi.generateStructuredJson(systemPrompt, userPrompt);
                JsonNode parsed = parseJsonObject(raw);
                if (parsed != null) {
                    return Optional.of(new JsonResult("openai", parsed));
                }
            } catch (Exception ex) {
                log.warn("OpenAI structured JSON call failed, checking secondary provider: {}",
                        ex.getClass().getSimpleName());
            }
        }

        if (gemini.isConfigured()) {
            try {
                String raw = gemini.generateJsonText(systemPrompt + "\n\n" + userPrompt);
                JsonNode parsed = parseJsonObject(raw);
                if (parsed != null) {
                    return Optional.of(new JsonResult("gemini", parsed));
                }
            } catch (Exception ex) {
                log.warn("Gemini structured JSON call failed, falling back to deterministic engine: {}",
                        ex.getClass().getSimpleName());
            }
        }

        return Optional.empty();
    }

    /**
     * Requests raw text JSON from Gemini (used by legacy question generator / answer evaluator endpoints).
     */
    public Optional<String> generateWithGemini(String prompt) {
        if (!gemini.isConfigured()) {
            return Optional.empty();
        }
        String raw = gemini.generateJsonText(prompt);
        return Optional.ofNullable(raw);
    }

    public JsonNode parseJsonObject(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ignored) {
            Matcher matcher = JSON_OBJECT_RX.matcher(raw);
            if (!matcher.find()) {
                return null;
            }
            try {
                return objectMapper.readTree(matcher.group());
            } catch (Exception ex) {
                return null;
            }
        }
    }

    public record JsonResult(String engine, JsonNode json) {
    }
}
