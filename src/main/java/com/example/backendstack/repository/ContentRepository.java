package com.example.backendstack.repository;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.constants.ContentConstants;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Data access for Content Library CMS collections, child blocks, and archive/restore operations.
 */
@Repository
@RequiredArgsConstructor
public class ContentRepository {

    private final SessionDb db;

    public <T> T inTransaction(Supplier<T> work) {
        return db.inTransaction(work);
    }

    public List<Map<String, Object>> findCollectionSummaries(List<String> allowedCollections) {
        String unionSql = allowedCollections.stream()
                .map(name -> String.format(
                        "SELECT '%s' AS \"Collection\", count(*) AS \"Total\", count(*) FILTER (WHERE %s) AS \"Published\" "
                                + "FROM %s WHERE deleted_at IS NULL",
                        Character.toUpperCase(name.charAt(0)) + name.substring(1),
                        "articles".equals(name) ? "coalesce(published_at <= now(),false)" : "is_published",
                        ContentConstants.TABLE_OVERRIDES.getOrDefault(name, name)))
                .reduce((a, b) -> a + " UNION ALL " + b)
                .orElseThrow();
        return db.queryList(unionSql);
    }

    public List<Map<String, Object>> findCourseChoices() {
        return db.queryList("SELECT value::text AS value, label FROM bs.course_choices()");
    }

    public List<Map<String, Object>> findTrackChoices() {
        return db.queryList("SELECT slug AS value, label FROM practice_tracks ORDER BY position");
    }

    public List<Map<String, Object>> findCollectionItems(
            String key,
            String titleExpr,
            String subtitleExpr,
            String publishedExpr,
            String extraCols,
            String table,
            String orderBy
    ) {
        List<Map<String, Object>> items = db.queryList(String.format(
                "SELECT t.%s AS id, %s AS title, %s AS subtitle, %s AS published, "
                        + "deleted_at AS \"deletedAt\", updated_at::text AS version%s "
                        + "FROM %s t ORDER BY %s",
                key, titleExpr, subtitleExpr, publishedExpr, extraCols, table, orderBy
        ));
        items.forEach(item -> {
            if (item.get("id") != null) {
                item.put("id", item.get("id").toString());
            }
            if (item.containsKey("tags")) {
                item.put("tags", db.toStringList(item.get("tags")));
            }
        });
        return items;
    }

    public int findNextPosition(String posTable) {
        return db.queryOne("SELECT coalesce(max(position),0)+1 AS next FROM " + posTable)
                .map(r -> ((Number) r.get("next")).intValue())
                .orElse(1);
    }

    public Optional<Map<String, Object>> archiveOrRestore(
            String table,
            String keyCol,
            Object keyVal,
            String version,
            String unpublishExpr,
            boolean restore
    ) {
        String sql = String.format(
                "UPDATE %s SET deleted_at=%s, %s, updated_at=clock_timestamp() "
                        + "WHERE %s=? AND updated_at::text=? AND deleted_at IS %sNULL "
                        + "RETURNING %s AS id, updated_at::text AS version",
                table, restore ? "NULL" : "now()", unpublishExpr, keyCol,
                restore ? "NOT " : "", keyCol
        );
        return db.queryOne(sql, keyVal, version);
    }

    public List<Map<String, Object>> findLegacyResources() {
        List<Map<String, Object>> items = db.queryList("""
                SELECT *, updated_at::text AS version, is_published AS published
                FROM resources
                WHERE deleted_at IS NULL
                ORDER BY position, id
                """);
        items.forEach(item -> item.put("tags", db.toStringList(item.get("tags"))));
        return items;
    }

    public Optional<Map<String, Object>> lockForUpdate(String table, String primaryCol, Object keyParam, String version) {
        return db.queryOne(
                "SELECT * FROM " + table + " WHERE " + primaryCol + "=? AND updated_at::text=? AND deleted_at IS NULL FOR UPDATE",
                keyParam, version
        );
    }

    public void updateRow(String table, String primaryCol, List<String> sets, List<Object> args) {
        db.update("UPDATE " + table + " SET " + String.join(",", sets) + ", updated_at=clock_timestamp() WHERE " + primaryCol + "=?",
                args.toArray());
    }

    public void insertRow(String table, List<String> colNames, List<String> placeholders, List<Object> args) {
        db.update("INSERT INTO " + table + " (" + String.join(",", colNames) + ") VALUES (" + String.join(",", placeholders) + ")",
                args.toArray());
    }

    public void upsertCourseCatalog(
            Object courseId,
            Object slug,
            Object position,
            Object levelLabel,
            Object icon,
            Object tags
    ) {
        java.sql.Array tagsArr = toTextArray(tags);
        db.update("""
                INSERT INTO course_catalog(course_id, slug, position, level_label, icon, tags)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(course_id) DO UPDATE SET
                  slug=?, position=?, level_label=?, icon=?, tags=?, updated_at=now()
                """,
                courseId, slug, position, levelLabel, icon, tagsArr,
                slug, position, levelLabel, icon, tagsArr);
    }

    public int countLessonSections(Object lessonId) {
        return db.queryOne("SELECT count(*) AS n FROM lesson_sections WHERE lesson_id=?", lessonId)
                .map(r -> ((Number) r.get("n")).intValue()).orElse(0);
    }

    public int countQuizQuestions(Object quizId) {
        return db.queryOne("SELECT count(*) AS n FROM quiz_questions WHERE quiz_id=?", quizId)
                .map(r -> ((Number) r.get("n")).intValue()).orElse(0);
    }

    public void upsertLessonSection(Object lessonId, int position, String anchor, Object title, Object content) {
        db.update("""
                INSERT INTO lesson_sections(lesson_id, position, anchor, title, content)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (lesson_id, position) DO UPDATE SET title=?, content=?
                """, lessonId, position, anchor, title, content, title, content);
    }

    public void upsertQuizQuestion(
            Object quizId,
            int position,
            Object prompt,
            List<String> options,
            int correctIndex,
            Object explanation
    ) {
        java.sql.Array optionsArr = toTextArray(options);
        db.update("""
                INSERT INTO quiz_questions(quiz_id, position, prompt, options, correct_index, explanation)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (quiz_id, position) DO UPDATE SET
                  prompt=?, options=?, correct_index=?, explanation=?
                """, quizId, position, prompt, optionsArr, correctIndex, explanation,
                prompt, optionsArr, correctIndex, explanation);
    }

    public int insertProblemVersion(
            String problemId,
            Object title,
            Object difficulty,
            String kind,
            Object task,
            Object description,
            Object examples,
            Object constraints,
            List<String> hints,
            Object starter,
            Object solution,
            Object referenceCode,
            List<String> criteria
    ) {
        return db.queryOne("""
                INSERT INTO problem_versions(problem_id, revision, title, difficulty, kind, task,
                  description, examples, "constraints", hints, starter, solution, reference_code, review_criteria)
                VALUES (?, (SELECT coalesce(max(revision),0)+1 FROM problem_versions WHERE problem_id=?),
                  ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?)
                RETURNING revision
                """,
                problemId, problemId, title, difficulty, kind, task, description, db.toJson(examples),
                toTextArray(constraints), toTextArray(hints), starter, solution, referenceCode,
                toTextArray(criteria)
        ).map(r -> ((Number) r.get("revision")).intValue()).orElseThrow();
    }

    public void insertPracticeCase(String problemId, int revision, int position, Object name, Object input, Object expected) {
        db.update(
                "INSERT INTO practice_cases(problem_id, revision, position, name, input, expected) VALUES (?, ?, ?, ?, ?, ?::jsonb)",
                problemId, revision, position, name, input, db.toJson(expected)
        );
    }

    public void publishProblemVersion(String problemId, int revision) {
        db.update("UPDATE problem_versions SET published_at=now() WHERE problem_id=? AND revision=?", problemId, revision);
    }

    public Optional<Map<String, Object>> findItemById(String table, String keyCol, Object keyParam, String publishedExpr) {
        return db.queryOne(
                "SELECT *, updated_at::text AS version, " + publishedExpr + " AS published "
                        + "FROM " + table + " WHERE " + keyCol + "=? AND deleted_at IS NULL",
                keyParam
        );
    }

    public Optional<Map<String, Object>> findCourseCatalogByCourseId(Object courseId) {
        return db.queryOne("SELECT slug, position, level_label, icon, tags FROM course_catalog WHERE course_id=?", courseId);
    }

    public List<Map<String, Object>> findLessonSections(Object lessonId) {
        return db.queryList("SELECT title, content FROM lesson_sections WHERE lesson_id=? ORDER BY position", lessonId);
    }

    public List<Map<String, Object>> findQuizQuestionsForEditor(Object quizId) {
        return db.queryList(
                "SELECT prompt, options, correct_index + 1 AS answer, explanation FROM quiz_questions WHERE quiz_id=? ORDER BY position",
                quizId);
    }

    public Optional<Map<String, Object>> findLatestProblemVersion(String problemId) {
        return db.queryOne("""
                SELECT revision, title, difficulty, kind, task, description, examples, "constraints",
                       hints, starter, solution, reference_code, review_criteria
                FROM problem_versions
                WHERE problem_id=?
                ORDER BY revision DESC LIMIT 1
                """, problemId);
    }

    public List<Map<String, Object>> findPracticeCases(String problemId, int revision) {
        return db.queryList(
                "SELECT name, input, expected FROM practice_cases WHERE problem_id=? AND revision=? ORDER BY position",
                problemId, revision);
    }

    public Object bindColumnValue(String col, Object val) {
        if (val == null) {
            return null;
        }
        if (ContentConstants.JSONB_COLUMNS.contains(col)) {
            return db.toJson(val);
        }
        if (ContentConstants.TEXT_ARRAY_COLUMNS.contains(col) && val instanceof List<?> list) {
            return toTextArray(list);
        }
        if (ContentConstants.UUID_COLUMNS.contains(col) && val instanceof String s) {
            return UUID.fromString(s);
        }
        if (ContentConstants.DATE_COLUMNS.contains(col) && val instanceof String s) {
            return Date.valueOf(s);
        }
        return val;
    }

    private java.sql.Array toTextArray(Object raw) {
        List<?> list = raw instanceof List<?> l ? l : List.of();
        return db.createArray("text", list.toArray());
    }
}
