package com.example.backendstack.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * Typed request and response DTOs for Content Library CMS endpoints.
 */
public final class ContentDtos {

    private ContentDtos() {
    }

    public record ArchiveRequest(String version) {
    }

    public record ArchiveResponse(String id, String version) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CollectionListResponse(
            List<Map<String, Object>> fields,
            List<Map<String, Object>> items,
            Integer next
    ) {
    }

    public record LegacyResourcesResponse(
            List<Map<String, Object>> items,
            List<String> categories,
            List<String> pricingOptions
    ) {
    }
}
