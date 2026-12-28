package com.example.backendstack.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access for learner state, progress tracking, practice drafts/attempts,
 * quizzes, voice interviews, password updates, and contact messages.
 */
@Repository
@RequiredArgsConstructor
public class LearningRepository {

    private static final String PUBLISHED_PROBLEM_SQL = """
            SELECT 1 FROM practice_problems p
            WHERE p.id = ? AND p.is_published AND EXISTS (
              SELECT 1 FROM problem_versions v WHERE v.problem_id = p.id AND v.published_at <= now()
            )
            """;

    private final SessionDb db;

    public void insertContactMessage(String firstName, String lastName, String email, String institution, String message) {
        db.update("""
                INSERT INTO contact_messages(first_name, last_name, email, institution, message)
                VALUES (?, ?, ?, ?, ?)
                """, firstName, lastName, email, institution, message);
    }

    public Optional<Map<String, Object>> findLearnerState(UUID userId) {
        return db.queryOne("""
                SELECT
                  (SELECT created_at FROM users WHERE id = ?) AS "joined",
                  ARRAY(SELECT resource_id FROM pinned_resources WHERE user_id = ? ORDER BY created_at) AS pins,
                  ARRAY(SELECT problem_id FROM practice_solves WHERE user_id = ? ORDER BY solved_at) AS solved,
                  ARRAY(SELECT badge_code FROM user_badges WHERE user_id = ? ORDER BY awarded_at) AS badges,
                  (SELECT preferences->'darkMode' FROM user_profile WHERE user_id = ?) AS "darkMode",
                  coalesce((SELECT jsonb_agg(jsonb_build_object(
                    'key', cc.slug || '/' || l.slug, 'at', d.completed_at, 'xp', d.xp
                  ) ORDER BY d.completed_at, l.id)
                  FROM lesson_completions d
                  JOIN lessons l ON l.id = d.lesson_id
                  JOIN course_catalog cc ON cc.course_id = l.course_id
                  WHERE d.user_id = ?), '[]') AS lessons
                """, userId, userId, userId, userId, userId, userId);
    }

    public int importGuestProgress(
            UUID userId,
            List<String> lessons,
            List<String> pins,
            List<String> solved
    ) {
        return db.inTransaction(() -> {
            java.sql.Array lessonsArr = db.createArray("text", lessons.toArray());
            java.sql.Array pinsArr = db.createArray("text", pins.toArray());
            java.sql.Array solvedArr = db.createArray("text", solved.toArray());

            return db.queryOne("""
                    WITH completed AS (
                      INSERT INTO lesson_completions(user_id, lesson_id)
                      SELECT ?, l.id FROM lessons l
                      JOIN course_catalog cc ON cc.course_id = l.course_id
                      JOIN courses c ON c.id = cc.course_id
                      WHERE c.is_published AND l.is_published AND (cc.slug || '/' || l.slug) = ANY(?::text[])
                      ON CONFLICT DO NOTHING RETURNING 1
                    ), pinned AS (
                      INSERT INTO pinned_resources(user_id, resource_id)
                      SELECT ?, id FROM resources WHERE is_published AND id = ANY(?::text[])
                      ON CONFLICT DO NOTHING RETURNING 1
                    ), checked AS (
                      INSERT INTO practice_solves(user_id, problem_id, source)
                      SELECT ?, id, 'manual' FROM practice_problems WHERE is_published AND id = ANY(?::text[])
                      ON CONFLICT DO NOTHING RETURNING 1
                    ) SELECT ((SELECT count(*) FROM completed)
                      + (SELECT count(*) FROM pinned) + (SELECT count(*) FROM checked))::int AS added
                    """, userId, lessonsArr, userId, pinsArr, userId, solvedArr)
                    .map(r -> ((Number) r.get("added")).intValue())
                    .orElse(0);
        });
    }

    public <T> T inTransaction(java.util.function.Supplier<T> work) {
        return db.inTransaction(work);
    }

    public Optional<String> fetchCurrentPasswordHash() {
        return db.queryOne("SELECT bs.password_hash() AS password").map(row -> (String) row.get("password"));
    }

    public boolean changePassword(String existingHash, String nextHash) {
        return db.queryOne("SELECT bs.change_password(?, ?) AS ok", existingHash, nextHash)
                .map(row -> Boolean.TRUE.equals(row.get("ok")))
                .orElse(false);
    }

    public boolean completeLesson(UUID userId, String courseSlug, String lessonSlug) {
        List<Map<String, Object>> rows = db.inTransaction(() -> db.queryList("""
                WITH target AS (
                  SELECT l.id FROM lessons l
                  JOIN course_catalog cc ON cc.course_id = l.course_id
                  JOIN courses c ON c.id = cc.course_id
                  WHERE cc.slug = ? AND l.slug = ? AND c.is_published AND l.is_published
                ), added AS (
                  INSERT INTO lesson_completions(user_id, lesson_id)
                  SELECT ?, id FROM target ON CONFLICT DO NOTHING RETURNING lesson_id
                ) SELECT id FROM target
                """, courseSlug, lessonSlug, userId));
        return !rows.isEmpty();
    }

    public void deleteListItem(String table, String column, UUID userId, String itemId) {
        db.update("DELETE FROM " + table + " WHERE user_id = ? AND " + column + " = ?", userId, itemId);
    }

    public boolean insertListItem(String table, String column, String catalogTable, boolean isSolved, UUID userId, String itemId) {
        String checkSql = isSolved
                ? PUBLISHED_PROBLEM_SQL
                : "SELECT 1 FROM " + catalogTable + " WHERE id = ? AND is_published";
        String insertSql = "WITH target AS (" + checkSql + "), added AS ("
                + "INSERT INTO " + table + "(user_id, " + column + (isSolved ? ", source" : "") + ") "
                + "SELECT ?, ?" + (isSolved ? ", 'manual'" : "") + " FROM target ON CONFLICT DO NOTHING"
                + ") SELECT 1 FROM target";

        List<Map<String, Object>> rows = db.inTransaction(() -> db.queryList(insertSql, itemId, userId, itemId));
        return !rows.isEmpty();
    }

    public void upsertDarkMode(UUID userId, boolean darkMode) {
        db.inTransaction(() -> {
            db.update("INSERT INTO user_profile(user_id) VALUES (?) ON CONFLICT DO NOTHING", userId);
            db.update("""
                    UPDATE user_profile
                    SET preferences = preferences || jsonb_build_object('darkMode', ?::boolean),
                        updated_at = now()
                    WHERE user_id = ?
                    """, darkMode, userId);
            return null;
        });
    }

    public Optional<Map<String, Object>> findDraft(UUID userId, String problemId) {
        return db.queryOne("""
                SELECT code, lock_version AS version
                FROM practice_drafts
                WHERE user_id = ? AND problem_id = ?
                """, userId, problemId);
    }

    public Optional<Integer> saveDraft(UUID userId, String problemId, String code, int version) {
        List<Map<String, Object>> rows = db.inTransaction(() -> {
            if (version == 0) {
                return db.queryList("""
                        INSERT INTO practice_drafts(user_id, problem_id, code)
                        SELECT ?, ?, ? WHERE EXISTS (""" + PUBLISHED_PROBLEM_SQL + """
                        ) ON CONFLICT DO NOTHING
                        RETURNING lock_version AS version
                        """, userId, problemId, code, problemId);
            }
            return db.queryList("""
                    UPDATE practice_drafts
                    SET code = ?, updated_at = now(), lock_version = lock_version + 1
                    WHERE user_id = ? AND problem_id = ? AND lock_version = ?
                      AND EXISTS (""" + PUBLISHED_PROBLEM_SQL + """
                    )
                    RETURNING lock_version AS version
                    """, code, userId, problemId, version, problemId);
        });
        return rows.isEmpty() ? Optional.empty() : Optional.of(((Number) rows.get(0).get("version")).intValue());
    }

    public boolean recordAttempt(
            UUID userId,
            String problemId,
            int revision,
            UUID requestId,
            String mode,
            String outcome,
            int duration,
            List<String> statuses,
            boolean interrupted
    ) {
        List<Map<String, Object>> rows = db.inTransaction(() -> {
            java.sql.Array statusesArr = db.createArray("text", statuses.toArray());
            return db.queryList("""
                    WITH eligible AS (
                      SELECT v.problem_id FROM problem_versions v
                      JOIN practice_problems p ON p.id = v.problem_id
                      WHERE p.is_published AND v.problem_id = ? AND v.revision = ? AND v.published_at <= now()
                        AND v.kind IN ('java', 'sql')
                        AND (? OR (cardinality(?::text[]) > 0 AND cardinality(?::text[]) = (
                          SELECT count(*) FROM practice_cases c
                          WHERE c.problem_id = ? AND c.revision = ? AND (? = 'submit' OR c.position <= 2))))
                    ), added AS (
                      INSERT INTO practice_attempts(user_id, problem_id, revision, request_id, mode, outcome, duration_ms)
                      SELECT ?, problem_id, ?, ?, ?, ?, ? FROM eligible
                      ON CONFLICT (user_id, request_id) DO NOTHING
                      RETURNING id, problem_id, revision, mode, outcome, user_id
                    ), results AS (
                      INSERT INTO practice_case_results(attempt_id, problem_id, revision, position, status)
                      SELECT a.id, a.problem_id, a.revision, r.position, r.status
                      FROM added a
                      CROSS JOIN unnest(?::text[]) WITH ORDINALITY AS r(status, position)
                    ), solved AS (
                      INSERT INTO practice_solves(user_id, problem_id, source)
                      SELECT user_id, problem_id, 'browser' FROM added
                      WHERE mode = 'submit' AND outcome = 'passed'
                      ON CONFLICT DO NOTHING
                    ) SELECT 1 FROM eligible
                    """,
                    problemId, revision, interrupted, statusesArr, statusesArr,
                    problemId, revision, mode,
                    userId, revision, requestId, mode, outcome, duration,
                    statusesArr);
        });
        return !rows.isEmpty();
    }

    public List<Map<String, Object>> findPublishedQuizzes(UUID userId) {
        return db.queryList("""
                SELECT q.id, q.title AS "Quiz", coalesce(c.title, 'General') AS "Course",
                  (SELECT count(*) FROM quiz_questions WHERE quiz_id = q.id) AS "Questions",
                  (SELECT count(*) FROM quiz_attempts WHERE quiz_id = q.id AND user_id = ? AND submitted_at IS NOT NULL) AS "Completed attempts"
                FROM quizzes q
                LEFT JOIN courses c ON c.id = q.course_id
                WHERE q.is_published AND (q.course_id IS NULL OR c.is_published)
                ORDER BY q.title
                """, userId);
    }

    public List<Map<String, Object>> findQuizQuestions(UUID quizId) {
        List<Map<String, Object>> items = db.queryList("""
                SELECT item.position, item.prompt, item.options
                FROM quiz_questions item
                JOIN quizzes q ON q.id = item.quiz_id
                LEFT JOIN courses c ON c.id = q.course_id
                WHERE q.id = ? AND q.is_published AND (q.course_id IS NULL OR c.is_published)
                ORDER BY item.position
                """, quizId);
        items.forEach(item -> item.put("options", db.toStringList(item.get("options"))));
        return items;
    }

    public List<Map<String, Object>> submitQuiz(UUID quizId, List<Integer> choices) {
        return db.inTransaction(() -> {
            java.sql.Array arr = db.createArray("integer", choices.toArray(Integer[]::new));
            return db.queryList("SELECT * FROM bs.submit_quiz(?, ?) ORDER BY position", quizId, arr);
        });
    }

    public void recordLessonVisit(UUID userId, String courseSlug, String lessonSlug) {
        db.update("""
                INSERT INTO lesson_visits(user_id, lesson_id)
                SELECT ?, l.id FROM lessons l
                JOIN course_catalog cc ON cc.course_id = l.course_id
                JOIN courses c ON c.id = l.course_id
                WHERE cc.slug = ? AND l.slug = ? AND l.is_published AND c.is_published
                ON CONFLICT DO NOTHING
                """, userId, courseSlug, lessonSlug);
    }
}
