package com.example.backendstack.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Loads key-value pairs from a local {@code .env} file into JVM system properties.
 */
public final class DotEnvLoader {

    private static final Pattern PLACEHOLDER_RX =
            Pattern.compile("^(your_.*|.*(_here|_example|_placeholder))$", Pattern.CASE_INSENSITIVE);

    private static final List<String> SECRET_KEYS = List.of(
            "JWT_SECRET", "JWT_REFRESH_SECRET",
            "RAZORPAY_KEY_ID", "RAZORPAY_KEY_SECRET", "RAZORPAY_WEBHOOK_SECRET",
            "GEMINI_API_KEY", "OPENAI_API_KEY", "AWS_ACCESS_KEY_ID", "AWS_SECRET_ACCESS_KEY",
            "BREVO_API_KEY", "RESEND_API_KEY", "SENDGRID_API_KEY"
    );

    private DotEnvLoader() {
    }

    public static void loadIfPresent() {
        Path envPath = resolveEnvPath();
        if (envPath == null) {
            return;
        }
        try {
            for (String rawLine : Files.readAllLines(envPath, StandardCharsets.UTF_8)) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = line.substring(0, eq).trim();
                String value = stripQuotes(line.substring(eq + 1).trim());

                if (SECRET_KEYS.contains(key) && PLACEHOLDER_RX.matcher(value).matches()) {
                    continue;
                }
                if (System.getenv(key) == null && System.getProperty(key) == null) {
                    System.setProperty(key, value);
                }
            }
        } catch (IOException ignored) {
            // Fall back to standard OS environment variables when .env cannot be read.
        }
    }

    private static Path resolveEnvPath() {
        for (Path candidate : List.of(
                Path.of(".env"),
                Path.of("backendstack-server", ".env"),
                Path.of("backendstack-server-java", ".env")
        )) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static String stripQuotes(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }
}
