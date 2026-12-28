package com.example.backendstack.mapper;

import com.example.backendstack.exception.ApiException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Converts article section blocks between database JSON storage and CMS editor form payloads.
 */
@Component
public class ContentMapper {

    private static final Pattern APPROVED_IMAGE_HOST_RX = Pattern.compile(
            "^https://(images\\.unsplash\\.com|diplo-media\\.s3\\.eu-central-1\\.amazonaws\\.com|storage\\.googleapis\\.com|images\\.pexels\\.com|encrypted-tbn0\\.gstatic\\.com)/"
    );
    private static final Pattern LOCAL_IMG_RX = Pattern.compile("^/(?![\\\\/])");

    public Map<String, Object> toEditorArticleSection(Map<String, Object> section) {
        Object type = section.get("type");
        Object heading = firstNonNull(section.get("heading"), section.get("title"), section.get("author"), section.get("alt"), "");
        Object content = firstNonNull(section.get("body"), section.get("items"), section.get("quote"), section.get("url"), "");
        String text = content instanceof List<?> list
                ? list.stream().map(String::valueOf).reduce((a, b) -> a + "\n" + b).orElse("")
                : String.valueOf(content);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("type", type);
        out.put("heading", heading);
        out.put("text", text);
        return out;
    }

    public Map<String, Object> toDbArticleSection(Map<String, Object> section, Map<String, Object> previous) {
        String type = (String) section.get("type");
        String heading = section.get("heading") instanceof String s ? s : "";
        String text = (String) section.get("text");

        Map<String, Object> old = previous != null && type.equals(previous.get("type"))
                ? new LinkedHashMap<>(previous) : new LinkedHashMap<>();
        List<String> lines = java.util.Arrays.stream(text.split("\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        if ("paragraphs".equals(type)) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("type", type);
            if (!heading.isEmpty()) {
                out.put("heading", heading);
            }
            out.put("body", lines);
            return out;
        }
        if ("quote".equals(type)) {
            old.put("type", type);
            if (!heading.isEmpty()) {
                old.put("author", heading);
            } else {
                old.remove("author");
            }
            old.put("quote", text);
            return old;
        }
        if (heading.isEmpty()) {
            throw ApiException.badRequest("Add a heading or image alt text to each section.");
        }
        if ("callout".equals(type)) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("type", type);
            out.put("title", heading);
            out.put("tone", old.getOrDefault("tone", "note"));
            out.put("body", text);
            return out;
        }
        if ("image".equals(type)) {
            if (!LOCAL_IMG_RX.matcher(text).find() && !APPROVED_IMAGE_HOST_RX.matcher(text).find()) {
                throw ApiException.badRequest("Use a local image or an approved image host.");
            }
            old.put("type", type);
            old.put("url", text);
            old.put("alt", heading);
            return old;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("type", type);
        out.put("heading", heading);
        out.put("items", lines);
        return out;
    }

    private static Object firstNonNull(Object... values) {
        for (Object v : values) {
            if (v != null) {
                return v;
            }
        }
        return null;
    }
}
