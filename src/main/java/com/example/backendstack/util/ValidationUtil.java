package com.example.backendstack.util;

import com.example.backendstack.exception.ApiException;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Shared input validation, sanitization, and UUID/number parsing helpers.
 */
public final class ValidationUtil {

    private static final Pattern HTML_TAG_RX = Pattern.compile("<[^>]*>?");
    private static final Pattern PROMPT_CLEAN_RX = Pattern.compile("[\\r\\n\\x00]+");

    private ValidationUtil() {
    }

    public static String sanitizeHtml(String str) {
        if (str == null) {
            return "";
        }
        return HTML_TAG_RX.matcher(str).replaceAll("").replace("\0", "").trim();
    }

    public static String cleanPromptText(Object raw, String fallback, int maxLen) {
        if (!(raw instanceof String s)) {
            return fallback;
        }
        String trimmed = PROMPT_CLEAN_RX.matcher(s).replaceAll(" ").trim();
        if (trimmed.length() > maxLen) {
            trimmed = trimmed.substring(0, maxLen);
        }
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    public static UUID parseUuid(String raw) {
        if (raw == null || raw.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public static boolean isWholeInt(Number n) {
        double d = n.doubleValue();
        return Double.isFinite(d) && d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE;
    }

    public static void require(boolean condition, String message) {
        if (!condition) {
            throw ApiException.badRequest(message);
        }
    }

    public static String truncate(String val, int maxLen) {
        if (val == null || val.isEmpty()) {
            return null;
        }
        return val.length() > maxLen ? val.substring(0, maxLen) : val;
    }
}
