package com.example.backendstack.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Arrays;
import java.util.List;

/**
 * Strongly-typed configuration properties bound from environment variables and {@code application.yml}.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String env,
        boolean behindNginx,
        String clientUrl,
        Security security,
        Db db,
        Razorpay razorpay,
        Gemini gemini,
        OpenAi openai,
        Interview interview
) {
    public boolean isProduction() {
        return "production".equalsIgnoreCase(env);
    }

    public List<String> allowedOrigins() {
        java.util.LinkedHashSet<String> origins = new java.util.LinkedHashSet<>();
        if (clientUrl != null && !clientUrl.isBlank()) {
            Arrays.stream(clientUrl.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(origins::add);
        }
        if (!isProduction()) {
            origins.add("http://localhost:3000");
            origins.add("http://127.0.0.1:3000");
        }
        return List.copyOf(origins);
    }

    public record Security(
            boolean verifyDbPrivileges,
            String jwtSecret,
            String jwtRefreshSecret,
            long accessTtlSeconds,
            long refreshTtlSeconds,
            int maxJsonBytes
    ) {
    }

    public record Db(
            String host,
            int port,
            String name,
            String caFile,
            String caPem,
            String sslMode,
            String runtimeUser,
            String runtimePassword,
            String authUser,
            String authPassword
    ) {
    }

    public record Razorpay(
            String keyId,
            String keySecret,
            String webhookSecret
    ) {
        public boolean isConfigured() {
            return keyId != null && !keyId.isBlank() && keySecret != null && !keySecret.isBlank();
        }
    }

    public record Gemini(
            String apiKey,
            String endpoint,
            int timeoutMs
    ) {
        public boolean isConfigured() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    public record OpenAi(
            String apiKey,
            String realtimeModel,
            String realtimeTranscriptionModel,
            String chatModel,
            int timeoutMs
    ) {
        public boolean isConfigured() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    public record Interview(
            String personalitiesLocation
    ) {
    }
}
