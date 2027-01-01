package com.example.backendstack.mapper;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.repository.SessionDb;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hydrates PostgreSQL JSONB/array columns into client-ready catalog structures.
 */
@Component
@RequiredArgsConstructor
public class CatalogMapper {

    private final SessionDb db;

    public Map<String, Object> hydrateArticleCard(Map<String, Object> row) {
        row.put("author", db.parseJson(row.get("author")));
        row.put("tags", db.toStringList(row.get("tags")));
        row.put("highlights", db.parseJson(row.get("highlights")));
        return row;
    }

    public Map<String, Object> hydrateArticleDetail(Map<String, Object> row) {
        Object rawMeta = row.remove("metadata");
        Object parsedMeta = db.parseJson(rawMeta);
        hydrateArticleCard(row);
        row.put("sections", db.parseJson(row.get("sections")));

        Map<String, Object> merged = new LinkedHashMap<>();
        if (parsedMeta instanceof Map<?, ?> metaMap) {
            metaMap.forEach((k, v) -> merged.put(String.valueOf(k), v));
        }
        merged.putAll(row);
        return merged;
    }

    public Map<String, Object> hydrateProblemDetail(Map<String, Object> record) {
        String kind = (String) record.remove("kind");
        String starter = (String) record.remove("starter");
        String referenceCode = (String) record.remove("reference_code");
        List<String> reviewCriteria = db.toStringList(record.remove("review_criteria"));
        Object cases = db.parseJson(record.remove("cases"));

        record.put("topics", db.toStringList(record.get("topics")));
        record.put("examples", db.parseJson(record.get("examples")));
        record.put("constraints", db.toStringList(record.get("constraints")));
        record.put("hints", db.toStringList(record.get("hints")));

        Map<String, Object> exercise = new LinkedHashMap<>();
        exercise.put("kind", kind);
        exercise.put("starter", starter);
        if ("java".equals(kind)) {
            exercise.put("tests", cases);
            exercise.put("reference", referenceCode);
        } else if ("sql".equals(kind)) {
            exercise.put("cases", cases);
        } else if ("review".equals(kind)) {
            exercise.put("criteria", reviewCriteria);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("siblings", db.parseJson(record.remove("siblings")));
        result.put("problem", record);
        result.put("exercise", exercise);
        return result;
    }
}
