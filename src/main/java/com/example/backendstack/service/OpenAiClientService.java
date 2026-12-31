package com.example.backendstack.service;

import com.example.backendstack.config.AppProperties;
import com.example.backendstack.exception.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-side OpenAI API client handling ephemeral WebRTC Realtime client secrets,
 * structured Chat Completions grading, and Whisper/Realtime audio transcription.
 */
@Service
@Slf4j
public class OpenAiClientService {

    private static final String REALTIME_CLIENT_SECRETS_URL = "https://api.openai.com/v1/realtime/client_secrets";
    private static final String REALTIME_CALLS_URL = "https://api.openai.com/v1/realtime/calls";
    private static final String CHAT_COMPLETIONS_URL = "https://api.openai.com/v1/chat/completions";
    private static final String AUDIO_TRANSCRIPTIONS_URL = "https://api.openai.com/v1/audio/transcriptions";

    private final RestClient restClient;
    private final AppProperties properties;

    public OpenAiClientService(RestClient.Builder builder, AppProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        int readTimeout = properties.openai() != null && properties.openai().timeoutMs() > 0
                ? properties.openai().timeoutMs() : 20_000;
        factory.setReadTimeout(readTimeout);
        this.restClient = builder.requestFactory(factory).build();
        this.properties = properties;
    }

    public boolean isConfigured() {
        return properties.openai() != null && properties.openai().isConfigured();
    }

    public EphemeralSessionResult createRealtimeClientSecret(String instructions, String voice) {
        if (!isConfigured()) {
            throw ApiException.serviceUnavailable("OpenAI Realtime voice is not configured.");
        }

        AppProperties.OpenAi cfg = properties.openai();
        String model = blankToDefault(cfg.realtimeModel(), "gpt-realtime-2.1");
        String txModel = blankToDefault(cfg.realtimeTranscriptionModel(), "gpt-live-transcribe");

        Map<String, Object> session = new LinkedHashMap<>();
        session.put("type", "realtime");
        session.put("model", model);
        session.put("instructions", instructions);
        session.put("audio", Map.of(
                "input", Map.of(
                        "transcription", Map.of("model", txModel),
                        "turn_detection", Map.of("type", "semantic_vad", "eagerness", "low",
                                "create_response", true, "interrupt_response", true)
                ),
                "output", Map.of("voice", voice)
        ));

        JsonNode response;
        try {
            response = restClient.post()
                    .uri(REALTIME_CLIENT_SECRETS_URL)
                    .header("Authorization", "Bearer " + cfg.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("session", session))
                    .retrieve()
                    .body(JsonNode.class);
        } catch (Exception ex) {
            log.warn("OpenAI Realtime client secret creation failed: {}", ex.getClass().getSimpleName());
            throw ApiException.serviceUnavailable("Unable to initialize OpenAI Realtime voice session.");
        }

        if (response == null) {
            throw ApiException.serviceUnavailable("Empty response from OpenAI Realtime.");
        }

        String secret = response.path("value").asText("");
        if (secret.isBlank()) {
            secret = response.path("client_secret").path("value").asText("");
        }
        if (secret.isBlank()) {
            throw ApiException.serviceUnavailable("Invalid client secret returned by OpenAI Realtime.");
        }

        long expEpoch = response.path("expires_at").asLong(0L);
        if (expEpoch <= 0L) {
            expEpoch = response.path("client_secret").path("expires_at").asLong(0L);
        }
        Instant expiresAt = expEpoch > 0L ? Instant.ofEpochSecond(expEpoch) : Instant.now().plusSeconds(60);

        return new EphemeralSessionResult(secret, expiresAt, model, REALTIME_CALLS_URL);
    }

    public String generateStructuredJson(String systemPrompt, String userPrompt) {
        return generateStructuredJson(systemPrompt, userPrompt, 0);
    }

    public String generateStructuredJson(String systemPrompt, String userPrompt, int tokenLimit) {
        if (!isConfigured()) {
            throw ApiException.serviceUnavailable("OpenAI chat engine is not configured.");
        }
        AppProperties.OpenAi cfg = properties.openai();
        String chatModel = blankToDefault(cfg.chatModel(), "gpt-4o-mini");

        Map<String, Object> body = new LinkedHashMap<>(Map.of(
                "model", chatModel,
                "temperature", 0.2,
                "response_format", Map.of("type", "json_object"),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)
                )
        ));
        if (tokenLimit > 0) body.put("max_completion_tokens", tokenLimit);

        JsonNode response = restClient.post()
                .uri(CHAT_COMPLETIONS_URL)
                .header("Authorization", "Bearer " + cfg.apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);

        if (response == null) {
            return "";
        }
        return response.path("choices").path(0).path("message").path("content").asText("");
    }

    public String transcribeAudio(byte[] audioBytes, String originalFilename) {
        if (!isConfigured()) {
            throw ApiException.serviceUnavailable("OpenAI audio transcription is not configured.");
        }
        AppProperties.OpenAi cfg = properties.openai();
        String txModel = blankToDefault(cfg.realtimeTranscriptionModel(), "whisper-1");
        String safeFilename = (originalFilename != null && !originalFilename.isBlank())
                ? originalFilename.replaceAll("[^a-zA-Z0-9._-]", "_")
                : "answer.webm";

        ByteArrayResource resource = new ByteArrayResource(audioBytes) {
            @Override
            public String getFilename() {
                return safeFilename;
            }
        };

        MultiValueMap<String, Object> multipart = new LinkedMultiValueMap<>();
        multipart.add("file", resource);
        multipart.add("model", txModel);
        multipart.add("language", "en");

        JsonNode response = restClient.post()
                .uri(AUDIO_TRANSCRIPTIONS_URL)
                .header("Authorization", "Bearer " + cfg.apiKey())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(multipart)
                .retrieve()
                .body(JsonNode.class);

        return response != null ? response.path("text").asText("").trim() : "";
    }

    private static String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    public record EphemeralSessionResult(
            String clientSecret,
            Instant expiresAt,
            String model,
            String callUrl
    ) {
    }
}
