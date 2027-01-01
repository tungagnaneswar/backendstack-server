package com.example.backendstack.repository;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.mapper.CatalogMapper;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Read-only public catalog queries. Never joins learner-specific data.
 */
@Repository
@RequiredArgsConstructor
public class CatalogRepository {

    private static final String PUBLISHED_PROBLEM_FROM = """
            FROM practice_problems p
            JOIN practice_tracks t ON t.slug = p.track_slug
            JOIN LATERAL (
              SELECT * FROM problem_versions
              WHERE problem_id = p.id AND published_at <= now()
              ORDER BY published_at DESC, revision DESC LIMIT 1
            ) v ON true
            WHERE p.is_published
            """;

    private static final String PROBLEM_SUMMARY_COLS = """
            p.id, p.track_slug AS track, p.company, p.topics, p.resource_url AS resource,
            v.title, v.difficulty
            """;

    private static final String ARTICLE_CARD_COLS = """
            slug, title, excerpt, author, tags, metadata->>'kind' AS kind,
            to_char(published_at AT TIME ZONE 'UTC', 'FMMonth FMDD, YYYY') AS "publishedAt",
            read_time AS "readTime", cover_image AS "coverImage",
            cover_theme AS "coverTheme", coalesce(metadata->'highlights','[]') AS highlights
            """;

    private final SessionDb db;
    private final CatalogMapper mapper;

    public List<Map<String, Object>> findCourses() {
        List<Map<String, Object>> rows = db.queryList("""
                SELECT c.id, cc.slug, c.title, coalesce(c.description, '') AS description,
                  coalesce(cc.level_label, c.level) AS level, cc.icon, cc.tags AS topics,
                  coalesce(jsonb_agg(jsonb_build_object(
                    'slug', l.slug, 'title', l.title, 'readTime', l.read_time, 'description', l.description
                  ) ORDER BY l.position) FILTER (WHERE l.id IS NOT NULL), '[]') AS lessons
                FROM course_catalog cc
                JOIN courses c ON c.id = cc.course_id
                LEFT JOIN lessons l ON l.course_id = c.id AND l.is_published
                WHERE c.is_published
                GROUP BY c.id, cc.course_id
                ORDER BY cc.position, cc.slug
                """);
        rows.forEach(row -> {
            row.put("topics", db.toStringList(row.get("topics")));
            row.put("lessons", db.parseJson(row.get("lessons")));
        });
        return rows;
    }

    public Optional<Map<String, Object>> findLesson(String courseSlug, String lessonSlug) {
        return db.queryOne("""
                SELECT l.slug, l.title, l.description, l.category, l.author, l.keywords,
                  l.read_time AS "readTime",
                  coalesce(to_char(l.published_at AT TIME ZONE 'UTC', 'YYYY-MM-DD'), '') AS date,
                  coalesce(jsonb_agg(jsonb_build_object('id', s.anchor, 'title', s.title, 'content', s.content)
                    ORDER BY s.position) FILTER (WHERE s.anchor IS NOT NULL), '[]') AS sections
                FROM course_catalog cc
                JOIN courses c ON c.id = cc.course_id
                JOIN lessons l ON l.course_id = c.id
                LEFT JOIN lesson_sections s ON s.lesson_id = l.id
                WHERE c.is_published AND l.is_published AND cc.slug = ? AND l.slug = ?
                GROUP BY l.id
                """, courseSlug, lessonSlug).map(row -> {
            row.put("keywords", db.toStringList(row.get("keywords")));
            row.put("sections", db.parseJson(row.get("sections")));
            return row;
        });
    }

    public List<Map<String, Object>> findTracks() {
        return db.queryList("SELECT slug, label FROM practice_tracks ORDER BY position");
    }

    public List<Map<String, Object>> findPracticeProblems(String track) {
        String sql = "SELECT " + PROBLEM_SUMMARY_COLS + " " + PUBLISHED_PROBLEM_FROM;
        List<Map<String, Object>> rows = track == null
                ? db.queryList(sql + " ORDER BY t.position, p.position")
                : db.queryList(sql + " AND p.track_slug = ? ORDER BY p.position", track);
        rows.forEach(row -> row.put("topics", db.toStringList(row.get("topics"))));
        return rows;
    }

    public Optional<Map<String, Object>> findProblem(String trackSlug, String problemId) {
        // Keep navigation and the open exercise on the same published snapshot.
        String siblings = """
                SELECT jsonb_agg(jsonb_build_object('id', p.id, 'title', v.title) ORDER BY p.position)
                """ + PUBLISHED_PROBLEM_FROM + " AND p.track_slug = ?";
        String sql = "SELECT " + PROBLEM_SUMMARY_COLS + """
                , v.revision, p.company_url AS "companyUrl", t.label AS "trackLabel",
                  v.task, v.description, v.examples, v.constraints, v.hints, v.solution,
                  v.kind, v.starter, v.reference_code, v.review_criteria,
                  (SELECT jsonb_agg(jsonb_build_object(
                     'name', name, CASE WHEN v.kind = 'java' THEN 'expression' ELSE 'setup' END, input,
                     'expected', expected) ORDER BY position)
                   FROM practice_cases WHERE problem_id = p.id AND revision = v.revision) AS cases
                """ + ", (" + siblings + ") AS siblings " + PUBLISHED_PROBLEM_FROM + " AND t.slug = ? AND p.id = ?";

        return db.queryOne(sql, trackSlug, trackSlug, problemId).map(mapper::hydrateProblemDetail);
    }

    public List<Map<String, Object>> findArticles() {
        List<Map<String, Object>> rows = db.queryList(
                "SELECT " + ARTICLE_CARD_COLS + " FROM articles WHERE published_at <= now() ORDER BY published_at DESC, position, slug"
        );
        rows.forEach(mapper::hydrateArticleCard);
        return rows;
    }

    public Optional<Map<String, Object>> findArticle(String slug) {
        return db.queryOne(
                "SELECT " + ARTICLE_CARD_COLS + ", sections, metadata FROM articles WHERE slug = ? AND published_at <= now()",
                slug
        ).map(mapper::hydrateArticleDetail);
    }

    public List<Map<String, Object>> findResources() {
        List<Map<String, Object>> rows = db.queryList("""
                SELECT id, title, url, category, description, tags, pricing
                FROM resources WHERE is_published ORDER BY position, id
                """);
        rows.forEach(row -> row.put("tags", db.toStringList(row.get("tags"))));
        return rows;
    }

    public Map<String, Object> findInterviewQuestions() {
        List<Map<String, Object>> rows = db.queryList("""
                SELECT category, jsonb_agg(jsonb_build_object(
                  'q', question, 'a', answer, 'example', example) ORDER BY position, id) AS questions
                FROM interview_questions
                WHERE is_published AND cardinality(voice_points) = 0
                GROUP BY category
                """);
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            result.put((String) row.get("category"), db.parseJson(row.get("questions")));
        }
        return result;
    }

    public record VoiceRubric(String question, String category, List<String> points, String answer) {}

    public Optional<VoiceRubric> findVoiceRubric(java.util.UUID id) {
        return db.queryOne("""
                SELECT category, question, answer, voice_points
                FROM interview_questions
                WHERE id = ? AND is_published AND cardinality(voice_points) > 0
                """, id).map(row -> new VoiceRubric((String) row.get("question"), (String) row.get("category"),
                List.copyOf(db.toStringList(row.get("voice_points"))), (String) row.get("answer")));
    }

    public List<Map<String, Object>> findVoiceQuestions() {
        List<Map<String, Object>> rows = db.queryList("""
                SELECT id, category, question, answer AS "suggestedAnswer", voice_points AS "expectedKeyPoints"
                FROM interview_questions
                WHERE is_published AND cardinality(voice_points) > 0
                ORDER BY position, id
                """);
        rows.forEach(row -> row.put("expectedKeyPoints", db.toStringList(row.get("expectedKeyPoints"))));
        return rows;
    }
}
