package com.example.backendstack.constants;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Content Library CMS table mappings, column metadata, and allowed option lists.
 */
public final class ContentConstants {

    private ContentConstants() {
    }

    public static final String STALE_CONFLICT_MSG = "This item changed. Refresh the library and try again.";

    public static final List<String> RESOURCE_CATEGORIES = List.of(
            "DSA & Roadmaps", "Java & Backend", "Frontend & UI", "SQL & Databases",
            "AI & Coding Tools", "Cloud & Hosting", "APIs & DevTools", "Auth, Email & Payments"
    );

    public static final List<String> RESOURCE_PRICING = List.of("Free", "Freemium", "Open Source");

    public static final Set<String> UUID_KEY_COLLECTIONS = Set.of("courses", "lessons", "quizzes", "interviews");

    public static final Map<String, String> TABLE_OVERRIDES = Map.of(
            "problems", "practice_problems",
            "interviews", "interview_questions"
    );

    public static final Map<String, String> TITLE_EXPRESSIONS = Map.of(
            "problems", "(SELECT title FROM problem_versions WHERE problem_id=t.id ORDER BY revision DESC LIMIT 1)",
            "interviews", "t.question"
    );

    public static final Map<String, String> SUBTITLE_EXPRESSIONS = Map.of(
            "courses", "t.level",
            "lessons", "t.category",
            "problems", "t.track_slug",
            "articles", "t.slug",
            "resources", "concat_ws(' · ',t.category,t.pricing)",
            "interviews", "t.category",
            "quizzes", "(SELECT count(*) FROM quiz_questions WHERE quiz_id=t.id) || ' questions'"
    );

    public static final Set<String> JSONB_COLUMNS = Set.of("author", "metadata", "sections", "examples");
    public static final Set<String> TEXT_ARRAY_COLUMNS = Set.of(
            "tags", "keywords", "voice_points", "constraints", "hints", "review_criteria"
    );
    public static final Set<String> UUID_COLUMNS = Set.of("course_id");
    public static final Set<String> DATE_COLUMNS = Set.of();

    public static final Set<String> VALID_PAYMENT_STATUSES = Set.of("created", "paid", "failed", "refunded");
}
