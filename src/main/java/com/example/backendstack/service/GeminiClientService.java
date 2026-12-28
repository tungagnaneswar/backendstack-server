package com.example.backendstack.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.example.backendstack.config.AppProperties;
import com.example.backendstack.exception.ApiException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Bounded-timeout REST client service for Gemini JSON generation using header authentication.
 */
@Service
public class GeminiClientService {

    private final RestClient restClient;
    private final AppProperties properties;

    public GeminiClientService(RestClient.Builder builder, AppProperties properties) {
        this.restClient = builder.build();
        this.properties = properties;
    }

    public boolean isConfigured() {
        return properties.gemini().isConfigured();
    }

    public String generateJsonText(String prompt) {
        if (!isConfigured()) {
            throw ApiException.serviceUnavailable("AI service not configured");
        }
        Map<String, Object> payload = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of(
                        "temperature", 0.7,
                        "maxOutputTokens", 1024,
                        "responseMimeType", "application/json"
                )
        );

        JsonNode result = restClient.post()
                .uri(properties.gemini().endpoint())
                .contentType(MediaType.APPLICATION_JSON)
                .header("x-goog-api-key", properties.gemini().apiKey())
                .body(payload)
                .retrieve()
                .body(JsonNode.class);

        if (result == null) {
            return "";
        }
        return result.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
    }
}
