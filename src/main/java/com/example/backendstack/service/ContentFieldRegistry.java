package com.example.backendstack.service;

import com.example.backendstack.constants.ContentConstants;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.repository.ContentRepository;
import com.example.backendstack.util.ValidationUtil;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Dynamic field schema registry and strict input parser for the Content Library CMS.
 */
@Service
public class ContentFieldRegistry {

    private static final Pattern SLUG_RX = Pattern.compile("^[a-z0-9][a-z0-9-]{0,159}$");
    private static final Pattern DATE_RX = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern RELATIVE_LINK_RX = Pattern.compile("^/(?![/\\\\])");
    private static final Pattern CONTROL_RX = Pattern.compile("[\\r\\n\\t]");

    private final ContentRepository contentRepository;
    private final Map<String, List<Map<String, Object>>> definitions;

    public ContentFieldRegistry(ContentRepository contentRepository) {
        this.contentRepository = contentRepository;
        this.definitions = buildDefinitions();
    }

    public List<Map<String, Object>> fieldsFor(String name) {
        List<Map<String, Object>> fields = definitions.get(name);
        if (fields == null) {
            throw ApiException.notFound("Collection not found.");
        }
        if ("lessons".equals(name) || "quizzes".equals(name)) {
            List<Map<String, Object>> choices = contentRepository.findCourseChoices();
            return fields.stream().map(f -> "course_id".equals(f.get("key")) ? withChoices(f, choices) : f).toList();
        }
        if ("problems".equals(name)) {
            List<Map<String, Object>> choices = contentRepository.findTrackChoices();
            return fields.stream().map(f -> "track_slug".equals(f.get("key")) ? withChoices(f, choices) : f).toList();
        }
        return fields;
    }

    public Map<String, Object> readFields(List<Map<String, Object>> fields, Map<String, Object> body) {
        if (body == null) {
            throw ApiException.badRequest("Invalid request.");
        }
        Map<String, Object> parsed = new LinkedHashMap<>();
        for (Map<String, Object> field : fields) {
            String key = (String) field.get("key");
            parsed.put(key, parseValue(field, body.get(key)));
        }
        return parsed;
    }

    @SuppressWarnings("unchecked")
    private Object parseValue(Map<String, Object> field, Object value) {
        String key = (String) field.get("key");
        String label = (String) field.get("label");
        String type = (String) field.get("type");
        boolean optional = Boolean.TRUE.equals(field.get("optional"));
        String invalid = "Check " + label + ".";

        if ("group".equals(type)) {
            if (!(value instanceof List<?> rows)) {
                throw ApiException.badRequest(invalid);
            }
            int min = ((Number) field.get("min")).intValue();
            int max = ((Number) field.get("max")).intValue();
            if (rows.size() < min || rows.size() > max) {
                throw ApiException.badRequest(invalid);
            }
            List<Map<String, Object>> childFields = (List<Map<String, Object>>) field.get("fields");
            List<Map<String, Object>> result = new ArrayList<>(rows.size());
            for (Object row : rows) {
                if (!(row instanceof Map<?, ?> rowMap)) {
                    throw ApiException.badRequest(invalid);
                }
                result.add(readFields(childFields, (Map<String, Object>) rowMap));
            }
            return result;
        }

        if ("boolean".equals(type)) {
            if (!(value instanceof Boolean b)) {
                throw ApiException.badRequest(invalid);
            }
            return b;
        }

        if ("tags".equals(type) || "lines".equals(type)) {
            if (optional && value == null) {
                return List.of();
            }
            if (!(value instanceof List<?> rawList)) {
                throw ApiException.badRequest(invalid);
            }
            int maxItems = "tags".equals(type) ? 20 : 100;
            int maxLen = "tags".equals(type) ? 100 : 4000;
            if ((!optional && rawList.isEmpty()) || rawList.size() > maxItems) {
                throw ApiException.badRequest(invalid);
            }
            List<String> items = new ArrayList<>(rawList.size());
            for (Object item : rawList) {
                items.add(requireText(item, maxLen, label));
            }
            return "tags".equals(type) ? List.copyOf(new LinkedHashSet<>(items)) : items;
        }

        if (optional && (value == null || "".equals(value))) {
            return null;
        }

        if ("number".equals(type)) {
            if (!(value instanceof Number n) || !ValidationUtil.isWholeInt(n) || n.intValue() <= 0) {
                throw ApiException.badRequest(invalid);
            }
            return n.intValue();
        }

        if ("decimal".equals(type)) {
            if (!(value instanceof Number n) || !Double.isFinite(n.doubleValue()) || n.doubleValue() < 0) {
                throw ApiException.badRequest(invalid);
            }
            double max = "price".equals(key) ? 99_999_999.99 : 9999.9;
            if (n.doubleValue() > max) {
                throw ApiException.badRequest(invalid);
            }
            return n.doubleValue();
        }

        if ("select".equals(type)) {
            List<?> choices = (List<?>) field.get("choices");
            boolean matched = choices.stream().anyMatch(c -> {
                if (c instanceof Map<?, ?> m) {
                    return String.valueOf(m.get("value")).equals(String.valueOf(value));
                }
                return String.valueOf(c).equals(String.valueOf(value));
            });
            if (!matched || !(value instanceof String)) {
                throw ApiException.badRequest(invalid);
            }
            return value;
        }

        int maxLen = "textarea".equals(type) ? 100_000 : "text".equals(type) ? 255 : 2048;
        String str = requireText(value, maxLen, label);

        if ("slug".equals(type) && !SLUG_RX.matcher(str).matches()) {
            throw ApiException.badRequest(invalid);
        }
        if ("date".equals(type)) {
            if (!DATE_RX.matcher(str).matches()) {
                throw ApiException.badRequest(invalid);
            }
            try {
                LocalDate.parse(str);
            } catch (DateTimeParseException ex) {
                throw ApiException.badRequest(invalid);
            }
        }
        if ("link".equals(type) && RELATIVE_LINK_RX.matcher(str).find() && !CONTROL_RX.matcher(str).find()) {
            return str;
        }
        if ("url".equals(type) || "link".equals(type)) {
            return validateHttpUrl(str);
        }
        return str;
    }

    private static String validateHttpUrl(String str) {
        try {
            URI uri = URI.create(str);
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || uri.getHost() == null || uri.getUserInfo() != null || uri.toASCIIString().length() > 2048) {
                throw ApiException.badRequest("Enter an HTTP or HTTPS URL without credentials.");
            }
            return uri.toASCIIString();
        } catch (IllegalArgumentException ex) {
            throw ApiException.badRequest("Enter an HTTP or HTTPS URL without credentials.");
        }
    }

    private static String requireText(Object value, int max, String label) {
        if (!(value instanceof String s) || s.trim().isEmpty() || s.contains("\0")
                || s.getBytes(StandardCharsets.UTF_8).length > max && s.length() > max) {
            throw ApiException.badRequest("Check " + label + " (up to " + max + " characters).");
        }
        if (s.length() > max) {
            throw ApiException.badRequest("Check " + label + " (up to " + max + " characters).");
        }
        return s.trim();
    }

    private static Map<String, Object> withChoices(Map<String, Object> field, List<Map<String, Object>> choices) {
        Map<String, Object> copy = new LinkedHashMap<>(field);
        copy.put("choices", choices);
        return copy;
    }

    private static Map<String, Object> field(String key, String label, String type, Map<String, Object> extra) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("key", key);
        map.put("label", label);
        map.put("type", type);
        map.putAll(extra);
        return map;
    }

    private static Map<String, Object> field(String key, String label) {
        return field(key, label, "text", Map.of());
    }

    private static Map<String, Object> field(String key, String label, String type) {
        return field(key, label, type, Map.of());
    }

    private static Map<String, Object> optional(String key, String label, String type) {
        return field(key, label, type, Map.of("optional", true));
    }

    private static Map<String, Object> optional(String key, String label) {
        return optional(key, label, "text");
    }

    private static Map<String, Object> select(String key, String label, List<String> choices) {
        return field(key, label, "select", Map.of("choices", choices));
    }

    private static Map<String, Object> group(String key, String label, List<Map<String, Object>> fields, int min, int max) {
        return field(key, label, "group", Map.of("fields", fields, "min", min, "max", max));
    }

    private static Map<String, List<Map<String, Object>>> buildDefinitions() {
        var title = field("title", "Title");
        var slug = field("slug", "URL slug", "slug", Map.of("hint", "Use lowercase letters, numbers and hyphens."));
        var description = field("description", "Description", "textarea");
        var position = field("position", "Display order", "number", Map.of("hint", "Smaller numbers appear first."));
        var tags = optional("tags", "Tags", "tags");
        var readTime = field("read_time", "Reading time", "text", Map.of("initial", "5 min read"));
        var category = field("category", "Category");
        var course = select("course_id", "Course", List.of());
        var optionalCourse = new LinkedHashMap<>(course);
        optionalCourse.put("optional", true);
        optionalCourse.put("hint", "Leave blank for a general quiz.");

        Map<String, List<Map<String, Object>>> defs = new LinkedHashMap<>();
        defs.put("resources", List.of(
                title, field("url", "Resource URL", "url"),
                select("category", "Category", ContentConstants.RESOURCE_CATEGORIES),
                description, tags,
                select("pricing", "Pricing", ContentConstants.RESOURCE_PRICING),
                position
        ));
        defs.put("courses", List.of(
                title, slug, optional("description", "Description", "textarea"),
                select("level", "Level", List.of("beginner", "intermediate", "advanced")),
                optional("level_label", "Level label"),
                optional("icon", "Icon name"),
                tags, position,
                field("price", "Price", "decimal", Map.of("initial", 0)),
                optional("duration_hours", "Duration in hours", "decimal"),
                optional("thumbnail_url", "Thumbnail URL", "link")
        ));
        defs.put("lessons", List.of(
                course, title, slug, description, category, field("author", "Author"), readTime,
                optional("keywords", "Keywords", "tags"), position,
                group("sections", "Section", List.of(title, field("content", "Lesson text (Markdown)", "textarea")), 1, 100)
        ));
        defs.put("interviews", List.of(
                category, field("question", "Interview question", "textarea"),
                field("answer", "Answer", "textarea"),
                optional("example", "Example", "textarea"),
                field("voice_points", "Voice practice key points", "lines", Map.of(
                        "optional", true,
                        "hint", "Leave empty for a reading question. Add one point per line for voice practice."
                )),
                position
        ));
        defs.put("articles", List.of(
                title, slug, field("excerpt", "Excerpt", "textarea"),
                field("author_name", "Author"), field("author_role", "Author role"),
                readTime, tags, position, optional("summary", "Summary", "textarea"),
                group("sections", "Section", List.of(
                        select("type", "Format", List.of("paragraphs", "bullets", "steps", "quote", "callout", "image")),
                        optional("heading", "Heading, attribution or image alt text"),
                        field("text", "Content", "textarea",
                                Map.of("hint", "Use one paragraph or list item per line. For images, enter an image URL."))
                ), 1, 100)
        ));
        defs.put("quizzes", List.of(
                title, optionalCourse,
                group("questions", "Question", List.of(
                        field("prompt", "Question", "textarea"),
                        field("options", "Answer options", "lines"),
                        field("answer", "Correct option number", "number",
                                Map.of("initial", 1, "hint", "Enter 1 for the first option, 2 for the second, and so on.")),
                        optional("explanation", "Explanation", "textarea")
                ), 1, 100)
        ));
        defs.put("problems", List.of(
                title, select("track_slug", "Practice track", List.of()),
                select("difficulty", "Difficulty", List.of("Easy", "Medium", "Hard")),
                select("kind", "Exercise type", List.of("review", "java", "sql")),
                field("company", "Company"), field("company_url", "Company URL", "url"),
                field("resource_url", "Resource link", "link"),
                field("topics", "Topics", "tags"), position,
                field("task", "Task", "textarea"), description,
                group("examples", "Example", List.of(
                        field("input", "Input", "textarea"),
                        field("output", "Output", "textarea"),
                        field("explanation", "Explanation", "textarea")
                ), 2, 2),
                field("constraints", "Constraints", "lines"),
                field("hints", "Two hints", "lines"),
                field("starter", "Starter code or prompt", "textarea"),
                field("solution", "Solution", "textarea"),
                optional("review_criteria", "Review criteria", "lines"),
                optional("reference_code", "Java reference code", "textarea"),
                group("cases", "Test case", List.of(
                        field("name", "Name"),
                        field("input", "Java expression or SQL setup", "textarea"),
                        field("expected", "Expected result", "textarea",
                                Map.of("hint", "Java expression or SQL rows such as [[1,2],[3,4]]."))
                ), 0, 100)
        ));
        return defs;
    }
}
