package com.example.backendstack.constants;

import java.util.List;
import java.util.Set;

/**
 * Role, permission, and HTTP security constants used across filters and authorization checks.
 */
public final class SecurityConstants {

    private SecurityConstants() {
    }

    public static final String ACCESS_COOKIE = "accessToken";
    public static final String REFRESH_COOKIE = "refreshToken";
    public static final String ACCOUNT_HEADER = "X-Account-Id";
    public static final String AUTH_ERROR_ATTR = "bs.auth.error";
    public static final String WEBHOOK_SIGNATURE_HEADER = "x-razorpay-signature";

    public static final Set<String> SAFE_HTTP_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    public static final Set<String> VALID_ROLES = Set.of("user", "admin", "superadmin");

    public static final List<String> COLLECTIONS = List.of(
            "courses", "lessons", "problems", "articles", "resources", "interviews", "quizzes"
    );

    public static final List<String> ALL_PERMISSIONS = List.of(
            "content", "courses", "lessons", "problems", "articles", "resources", "interviews", "quizzes",
            "users", "analytics", "billing"
    );

    public static final Set<String> COLLECTION_SET = Set.copyOf(COLLECTIONS);
    public static final Set<String> PERMISSION_SET = Set.copyOf(ALL_PERMISSIONS);
}
