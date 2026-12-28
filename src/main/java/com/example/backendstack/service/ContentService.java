package com.example.backendstack.service;

import lombok.RequiredArgsConstructor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.backendstack.constants.ContentConstants;
import com.example.backendstack.constants.SecurityConstants;
import com.example.backendstack.dto.ContentDtos.ArchiveResponse;
import com.example.backendstack.dto.ContentDtos.CollectionListResponse;
import com.example.backendstack.dto.ContentDtos.LegacyResourcesResponse;
import com.example.backendstack.security.PermissionService;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.exception.GlobalExceptionHandler;
import com.example.backendstack.mapper.ContentMapper;
import com.example.backendstack.repository.ContentRepository;
import com.example.backendstack.repository.SessionDb;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Business logic for the Content Library CMS supporting all 7 collections with optimistic
 * locking, soft-delete/restore, versioned practice problems, and dynamic schema generation.
 */
@Service
@RequiredArgsConstructor
public class ContentService {

    private final ContentRepository contentRepository;
    private final SessionDb db;
    private final ContentFieldRegistry registry;
    private final ContentMapper contentMapper;
    private final PermissionService perm;
    private final ObjectMapper objectMapper;

    public List<Map<String, Object>> summary(UserPrincipal user) {
        List<String> allowed = SecurityConstants.COLLECTIONS.stream()
                .filter(name -> perm.isAllowed(user, name))
                .toList();
        if (allowed.isEmpty()) {
            throw ApiException.forbidden("Content access required.");
        }
        return runCmsTransaction(() -> contentRepository.findCollectionSummaries(allowed));
    }

    public CollectionListResponse list(String name) {
        validateCollection(name);
        return runCmsTransaction(() -> {
            List<Map<String, Object>> fields = registry.fieldsFor(name);
            String table = tableFor(name);
            String key = keyFor(name);
            String title = ContentConstants.TITLE_EXPRESSIONS.getOrDefault(name, "t.title");
            String extra = "resources".equals(name) ? ", t.tags, t.url" : "";
            String order = "resources".equals(name) ? "t.position, t.id" : "t.updated_at DESC, t." + key;

            List<Map<String, Object>> items = contentRepository.findCollectionItems(
                    key, title, ContentConstants.SUBTITLE_EXPRESSIONS.get(name),
                    publishedExpr(name), extra, table, order);

            Integer next = null;
            if (fields.stream().anyMatch(f -> "position".equals(f.get("key")))) {
                String posTable = "courses".equals(name) ? "course_catalog" : table;
                next = contentRepository.findNextPosition(posTable);
            }
            return new CollectionListResponse(fields, items, next);
        });
    }

    public Map<String, Object> getDetails(String name, String rawId) {
        validateCollection(name);
        return runCmsTransaction(() -> loadDetails(name, rawId));
    }

    public Map<String, Object> create(String name, Map<String, Object> body) {
        validateCollection(name);
        return runCmsTransaction(() -> save(name, null, body));
    }

    public Map<String, Object> update(String name, String rawId, Map<String, Object> body) {
        validateCollection(name);
        return runCmsTransaction(() -> save(name, rawId, body));
    }

    public ArchiveResponse archive(String name, String rawId, String version, boolean restore) {
        validateCollection(name);
        return runCmsTransaction(() -> {
            Map<String, Object> item = contentRepository.archiveOrRestore(
                            tableFor(name), keyFor(name), toPrimaryKey(name, rawId),
                            version, unpublishExpr(name), restore)
                    .orElseThrow(() -> ApiException.conflict(ContentConstants.STALE_CONFLICT_MSG));
            return new ArchiveResponse(
                    item.get("id") != null ? item.get("id").toString() : null,
                    (String) item.get("version")
            );
        });
    }

    public LegacyResourcesResponse listLegacyResources() {
        return runCmsTransaction(() -> new LegacyResourcesResponse(
                contentRepository.findLegacyResources(),
                ContentConstants.RESOURCE_CATEGORIES,
                ContentConstants.RESOURCE_PRICING
        ));
    }

    private Map<String, Object> save(String name, String existingKey, Map<String, Object> body) {
        List<Map<String, Object>> fields = registry.fieldsFor(name);
        Map<String, Object> data = registry.readFields(fields, body);
        if (!(body.get("published") instanceof Boolean pub)) {
            throw ApiException.badRequest("Choose a publication status.");
        }
        data.put("published", pub);

        String id = existingKey != null ? existingKey
                : ("articles".equals(name) ? (String) data.get("slug") : UUID.randomUUID().toString());
        Object keyParam = toPrimaryKey(name, id);
        String table = tableFor(name);
        String primaryCol = keyFor(name);

        Map<String, Object> old = null;
        if (existingKey != null) {
            String version = body.get("version") instanceof String s ? s : null;
            old = contentRepository.lockForUpdate(table, primaryCol, keyParam, version)
                    .orElseThrow(() -> ApiException.conflict(ContentConstants.STALE_CONFLICT_MSG));
        }

        Map<String, Object> values = buildColumnValues(name, data, old);
        List<String> cols = new ArrayList<>(values.keySet());

        if (existingKey != null) {
            List<String> sets = new ArrayList<>(cols.size());
            List<Object> args = new ArrayList<>(cols.size() + 1);
            for (String col : cols) {
                sets.add("\"" + col + "\"=" + placeholderFor(col));
                args.add(contentRepository.bindColumnValue(col, values.get(col)));
            }
            args.add(keyParam);
            contentRepository.updateRow(table, primaryCol, sets, args);
        } else {
            List<String> colNames = new ArrayList<>(cols.size() + 1);
            List<String> placeholders = new ArrayList<>(cols.size() + 1);
            List<Object> args = new ArrayList<>(cols.size() + 1);
            colNames.add(primaryCol);
            placeholders.add("?");
            args.add(keyParam);
            for (String col : cols) {
                colNames.add("\"" + col + "\"");
                placeholders.add(placeholderFor(col));
                args.add(contentRepository.bindColumnValue(col, values.get(col)));
            }
            contentRepository.insertRow(table, colNames, placeholders, args);
        }

        saveChildren(name, id, keyParam, data);
        return loadDetails(name, id);
    }

    @SuppressWarnings("unchecked")
    private void saveChildren(String name, String rawId, Object keyParam, Map<String, Object> data) {
        if ("courses".equals(name)) {
            contentRepository.upsertCourseCatalog(
                    keyParam, data.get("slug"), data.get("position"),
                    data.get("level_label"), data.get("icon"), data.get("tags"));
            return;
        }

        if ("lessons".equals(name) || "quizzes".equals(name)) {
            boolean isLesson = "lessons".equals(name);
            List<Map<String, Object>> blocks = (List<Map<String, Object>>) data.get(isLesson ? "sections" : "questions");
            int priorCount = isLesson
                    ? contentRepository.countLessonSections(keyParam)
                    : contentRepository.countQuizQuestions(keyParam);
            if (blocks.size() < priorCount) {
                throw ApiException.badRequest("Existing sections and questions must be retained.");
            }
            for (int i = 0; i < blocks.size(); i++) {
                Map<String, Object> block = blocks.get(i);
                int pos = i + 1;
                if (isLesson) {
                    contentRepository.upsertLessonSection(
                            keyParam, pos, UUID.randomUUID().toString(), block.get("title"), block.get("content"));
                } else {
                    List<String> options = (List<String>) block.get("options");
                    int answer = ((Number) block.get("answer")).intValue();
                    if (options.size() < 2 || answer > options.size()) {
                        throw ApiException.badRequest("Check the answer number and enter at least two options for each question.");
                    }
                    contentRepository.upsertQuizQuestion(
                            keyParam, pos, block.get("prompt"), options, answer - 1, block.get("explanation"));
                }
            }
            return;
        }

        if ("problems".equals(name)) {
            String kind = (String) data.get("kind");
            boolean isReview = "review".equals(kind);
            List<String> hints = (List<String>) data.get("hints");
            List<String> criteria = (List<String>) data.get("review_criteria");
            List<Map<String, Object>> cases = (List<Map<String, Object>>) data.get("cases");

            if (hints.size() != 2) {
                throw ApiException.badRequest("Enter exactly two hints.");
            }
            boolean validCases = isReview
                    ? (!criteria.isEmpty() && cases.isEmpty())
                    : (cases.size() >= 2 && criteria.isEmpty());
            if (!validCases) {
                throw ApiException.badRequest("Use criteria for review exercises, or at least two test cases for Java and SQL.");
            }
            if ("java".equals(kind) && (data.get("reference_code") == null || ((String) data.get("reference_code")).isBlank())) {
                throw ApiException.badRequest("Add a Java reference solution.");
            }

            int revision = contentRepository.insertProblemVersion(
                    rawId, data.get("title"), data.get("difficulty"), kind, data.get("task"),
                    data.get("description"), data.get("examples"), data.get("constraints"), hints,
                    data.get("starter"), data.get("solution"), data.get("reference_code"), criteria);

            for (int i = 0; i < cases.size(); i++) {
                Map<String, Object> test = cases.get(i);
                Object expected = test.get("expected");
                if ("sql".equals(kind)) {
                    expected = parseNumericMatrix(String.valueOf(expected));
                }
                contentRepository.insertPracticeCase(rawId, revision, i + 1, test.get("name"), test.get("input"), expected);
            }
            if (Boolean.TRUE.equals(data.get("published"))) {
                contentRepository.publishProblemVersion(rawId, revision);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> buildColumnValues(String name, Map<String, Object> data, Map<String, Object> old) {
        Map<String, Object> values = new LinkedHashMap<>(data);
        boolean isPublished = Boolean.TRUE.equals(values.remove("published"));

        if ("articles".equals(name)) {
            List<Map<String, Object>> newSections = (List<Map<String, Object>>) data.get("sections");
            List<Map<String, Object>> oldSections = old != null && db.parseJson(old.get("sections")) instanceof List<?> l
                    ? (List<Map<String, Object>>) l : List.of();
            if (old != null && newSections.size() < oldSections.size()) {
                throw ApiException.badRequest("Keep existing sections when editing an article.");
            }
            if (old != null && !String.valueOf(old.get("slug")).equals(data.get("slug"))) {
                throw ApiException.badRequest("Published article URLs are stable. Keep the existing slug.");
            }

            values.remove("slug");
            values.remove("author_name");
            values.remove("author_role");
            values.remove("summary");

            Map<String, Object> oldAuthor = old != null && db.parseJson(old.get("author")) instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : Map.of();
            Map<String, Object> author = new LinkedHashMap<>(oldAuthor);
            author.put("name", data.get("author_name"));
            author.put("role", data.get("author_role"));
            values.put("author", author);

            Map<String, Object> oldMeta = old != null && db.parseJson(old.get("metadata")) instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : Map.of();
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("highlights", List.of());
            metadata.put("bestFor", List.of());
            metadata.put("watchFor", List.of());
            metadata.put("quickPrompts", List.of());
            metadata.put("modelTiers", List.of());
            metadata.put("pricingOverview", "");
            metadata.put("updateCadence", "");
            metadata.putAll(oldMeta);
            metadata.put("summary", data.get("summary") != null ? data.get("summary") : data.get("excerpt"));
            values.put("metadata", metadata);

            List<Map<String, Object>> rendered = new ArrayList<>(newSections.size());
            for (int i = 0; i < newSections.size(); i++) {
                Map<String, Object> prev = i < oldSections.size() ? oldSections.get(i) : null;
                rendered.add(contentMapper.toDbArticleSection(newSections.get(i), prev));
            }
            values.put("sections", rendered);
            values.put("cover_theme", old != null && old.get("cover_theme") != null
                    ? old.get("cover_theme") : "from-teal-500/10 to-sky-500/10");

            Timestamp existingPublishedAt = old != null ? (Timestamp) old.get("published_at") : null;
            if (isPublished) {
                values.put("published_at",
                        existingPublishedAt != null && !existingPublishedAt.toInstant().isAfter(Instant.now())
                                ? existingPublishedAt : Timestamp.from(Instant.now()));
            } else {
                values.put("published_at", null);
            }
            return values;
        }

        values.put("is_published", isPublished);

        if ("lessons".equals(name)) {
            values.remove("sections");
            if (isPublished) {
                Timestamp oldPub = old != null ? (Timestamp) old.get("published_at") : null;
                values.put("published_at", oldPub != null ? oldPub : Timestamp.from(Instant.now()));
            }
        } else if ("quizzes".equals(name)) {
            values.remove("questions");
        } else if ("courses".equals(name)) {
            for (String key : List.of("slug", "position", "level_label", "icon", "tags")) {
                values.remove(key);
            }
        } else if ("problems".equals(name)) {
            Map<String, Object> probCols = new LinkedHashMap<>();
            for (String key : List.of("track_slug", "position", "company", "company_url", "resource_url", "topics")) {
                probCols.put(key, data.get(key));
            }
            probCols.put("is_published", isPublished);
            return probCols;
        }
        return values;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> loadDetails(String name, String rawId) {
        Object keyParam = toPrimaryKey(name, rawId);
        Map<String, Object> item = contentRepository.findItemById(tableFor(name), keyFor(name), keyParam, publishedExpr(name))
                .orElseThrow(() -> ApiException.notFound("This item is unavailable."));

        if (item.get("id") != null) {
            item.put("id", item.get("id").toString());
        }

        switch (name) {
            case "courses" -> {
                contentRepository.findCourseCatalogByCourseId(keyParam).ifPresent(info -> {
                    info.put("tags", db.toStringList(info.get("tags")));
                    item.putAll(info);
                });
                if (item.get("price") instanceof BigDecimal bd) {
                    item.put("price", bd.doubleValue());
                }
                if (item.get("duration_hours") instanceof BigDecimal bd) {
                    item.put("duration_hours", bd.doubleValue());
                }
            }
            case "lessons" -> {
                item.put("keywords", db.toStringList(item.get("keywords")));
                item.put("sections", contentRepository.findLessonSections(keyParam));
            }
            case "quizzes" -> {
                List<Map<String, Object>> questions = contentRepository.findQuizQuestionsForEditor(keyParam);
                questions.forEach(q -> q.put("options", db.toStringList(q.get("options"))));
                item.put("questions", questions);
            }
            case "articles" -> {
                item.put("tags", db.toStringList(item.get("tags")));
                Map<String, Object> author = db.parseJson(item.get("author")) instanceof Map<?, ?> m
                        ? (Map<String, Object>) m : Map.of();
                Map<String, Object> metadata = db.parseJson(item.get("metadata")) instanceof Map<?, ?> m
                        ? (Map<String, Object>) m : Map.of();
                List<Map<String, Object>> sections = db.parseJson(item.get("sections")) instanceof List<?> l
                        ? (List<Map<String, Object>>) l : List.of();
                item.put("author_name", author.get("name"));
                item.put("author_role", author.get("role"));
                item.put("summary", metadata.get("summary"));
                item.put("sections", sections.stream().map(contentMapper::toEditorArticleSection).toList());
            }
            case "problems" -> {
                item.put("topics", db.toStringList(item.get("topics")));
                Map<String, Object> latest = contentRepository.findLatestProblemVersion(rawId).orElse(Map.of());
                latest.forEach((k, v) -> {
                    if ("examples".equals(k)) {
                        item.put(k, db.parseJson(v));
                    } else if (Set.of("constraints", "hints", "review_criteria").contains(k)) {
                        item.put(k, db.toStringList(v));
                    } else {
                        item.put(k, v);
                    }
                });
                Integer rev = latest.get("revision") instanceof Number n ? n.intValue() : null;
                List<Map<String, Object>> cases = rev == null
                        ? List.of() : contentRepository.findPracticeCases(rawId, rev);
                for (Map<String, Object> test : cases) {
                    Object parsedExpected = db.parseJson(test.get("expected"));
                    test.put("expected", "sql".equals(item.get("kind")) ? db.toJson(parsedExpected) : parsedExpected);
                }
                item.put("cases", cases);
            }
            case "resources" -> item.put("tags", db.toStringList(item.get("tags")));
            case "interviews" -> item.put("voice_points", db.toStringList(item.get("voice_points")));
            default -> {
            }
        }
        return item;
    }

    private List<List<Number>> parseNumericMatrix(String raw) {
        try {
            Object parsed = objectMapper.readValue(raw, Object.class);
            if (!(parsed instanceof List<?> outer)) {
                throw ApiException.badRequest("Use numeric rows for SQL results, for example [[1,2],[3,4]].");
            }
            List<List<Number>> matrix = new ArrayList<>(outer.size());
            for (Object rowObj : outer) {
                if (!(rowObj instanceof List<?> row)) {
                    throw ApiException.badRequest("Use numeric rows for SQL results, for example [[1,2],[3,4]].");
                }
                List<Number> nums = new ArrayList<>(row.size());
                for (Object cell : row) {
                    if (!(cell instanceof Number n) || !Double.isFinite(n.doubleValue())) {
                        throw ApiException.badRequest("Use numeric rows for SQL results, for example [[1,2],[3,4]].");
                    }
                    nums.add(n);
                }
                matrix.add(nums);
            }
            return matrix;
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.badRequest("Use numeric rows for SQL results, for example [[1,2],[3,4]].");
        }
    }

    private <T> T runCmsTransaction(Supplier<T> work) {
        try {
            return contentRepository.inTransaction(work);
        } catch (DataAccessException ex) {
            String sqlState = GlobalExceptionHandler.extractSqlState(ex);
            if ("23505".equals(sqlState)) {
                throw ApiException.conflict("That URL or position is already reserved. Check Trash or choose another.");
            }
            if ("42501".equals(sqlState)) {
                throw ApiException.forbidden("Content access required.");
            }
            if (sqlState != null && Set.of("23514", "23503", "22P02", "22003", "22007").contains(sqlState)) {
                throw ApiException.badRequest("Check the form values and related content.");
            }
            throw ex;
        }
    }

    private static String placeholderFor(String col) {
        return ContentConstants.JSONB_COLUMNS.contains(col) ? "?::jsonb" : "?";
    }

    private Object toPrimaryKey(String name, String rawId) {
        if (ContentConstants.UUID_KEY_COLLECTIONS.contains(name)) {
            try {
                return UUID.fromString(rawId);
            } catch (IllegalArgumentException ex) {
                throw ApiException.badRequest("Check the form values and related content.");
            }
        }
        return rawId;
    }

    private static void validateCollection(String name) {
        if (!SecurityConstants.COLLECTION_SET.contains(name)) {
            throw ApiException.notFound("Collection not found.");
        }
    }

    private static String tableFor(String name) {
        return ContentConstants.TABLE_OVERRIDES.getOrDefault(name, name);
    }

    private static String keyFor(String name) {
        return "articles".equals(name) ? "slug" : "id";
    }

    private static String publishedExpr(String name) {
        return "articles".equals(name) ? "coalesce(published_at <= now(),false)" : "is_published";
    }

    private static String unpublishExpr(String name) {
        return "articles".equals(name) ? "published_at=NULL" : "is_published=false";
    }
}
