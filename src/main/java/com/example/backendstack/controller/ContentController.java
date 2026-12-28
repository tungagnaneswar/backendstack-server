package com.example.backendstack.controller;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.dto.ContentDtos.ArchiveRequest;
import com.example.backendstack.dto.ContentDtos.ArchiveResponse;
import com.example.backendstack.dto.ContentDtos.CollectionListResponse;
import com.example.backendstack.dto.ContentDtos.LegacyResourcesResponse;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.service.ContentService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Permission-scoped CMS endpoints for all 7 content collections ({@code /api/learning/admin/content/**})
 * plus legacy {@code /api/learning/admin/resources} routes.
 */
@RestController
@RequestMapping("/api/learning/admin")
@RequiredArgsConstructor
public class ContentController {

    private static final String COLLECTION_PATTERN = "{name:courses|lessons|problems|articles|resources|interviews|quizzes}";

    private final ContentService contentService;

    @GetMapping("/content")
    @PreAuthorize("@perm.anyContent()")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> summary(
            @AuthenticationPrincipal UserPrincipal user
    ) {
        return ApiResponse.ok(contentService.summary(user));
    }

    @GetMapping("/content/" + COLLECTION_PATTERN)
    @PreAuthorize("@perm.has(#name)")
    public ApiResponse.SuccessPayload<CollectionListResponse> list(@PathVariable String name) {
        return ApiResponse.ok(contentService.list(name));
    }

    @GetMapping("/content/" + COLLECTION_PATTERN + "/{id}")
    @PreAuthorize("@perm.has(#name)")
    public ApiResponse.SuccessPayload<Map<String, Object>> details(
            @PathVariable String name,
            @PathVariable String id
    ) {
        return ApiResponse.ok(contentService.getDetails(name, id));
    }

    @PostMapping("/content/" + COLLECTION_PATTERN)
    @PreAuthorize("@perm.has(#name)")
    public ApiResponse.SuccessPayload<Map<String, Object>> create(
            @PathVariable String name,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        return ApiResponse.ok(contentService.create(name, body != null ? body : Map.of()));
    }

    @PutMapping("/content/" + COLLECTION_PATTERN + "/{id}")
    @PreAuthorize("@perm.has(#name)")
    public ApiResponse.SuccessPayload<Map<String, Object>> update(
            @PathVariable String name,
            @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        return ApiResponse.ok(contentService.update(name, id, body != null ? body : Map.of()));
    }

    @DeleteMapping("/content/" + COLLECTION_PATTERN + "/{id}")
    @PreAuthorize("@perm.has(#name)")
    public ApiResponse.SuccessPayload<ArchiveResponse> trash(
            @PathVariable String name,
            @PathVariable String id,
            @RequestBody(required = false) ArchiveRequest request
    ) {
        return ApiResponse.ok(contentService.archive(name, id, request != null ? request.version() : null, false));
    }

    @PostMapping("/content/" + COLLECTION_PATTERN + "/{id}/restore")
    @PreAuthorize("@perm.has(#name)")
    public ApiResponse.SuccessPayload<ArchiveResponse> restore(
            @PathVariable String name,
            @PathVariable String id,
            @RequestBody(required = false) ArchiveRequest request
    ) {
        return ApiResponse.ok(contentService.archive(name, id, request != null ? request.version() : null, true));
    }

    @GetMapping("/resources")
    @PreAuthorize("@perm.has('resources')")
    public ApiResponse.SuccessPayload<LegacyResourcesResponse> legacyResources() {
        return ApiResponse.ok(contentService.listLegacyResources());
    }

    @PostMapping("/resources")
    @PreAuthorize("@perm.has('resources')")
    public ApiResponse.SuccessPayload<Map<String, Object>> createLegacyResource(
            @RequestBody(required = false) Map<String, Object> body
    ) {
        return ApiResponse.ok(contentService.create("resources", body != null ? body : Map.of()));
    }

    @PutMapping("/resources/{id}")
    @PreAuthorize("@perm.has('resources')")
    public ApiResponse.SuccessPayload<Map<String, Object>> updateLegacyResource(
            @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        return ApiResponse.ok(contentService.update("resources", id, body != null ? body : Map.of()));
    }

    @DeleteMapping("/resources/{id}")
    @PreAuthorize("@perm.has('resources')")
    public ApiResponse.SuccessPayload<ArchiveResponse> deleteLegacyResource(
            @PathVariable String id,
            @RequestBody(required = false) ArchiveRequest request
    ) {
        return ApiResponse.ok(contentService.archive("resources", id, request != null ? request.version() : null, false));
    }
}
