package com.example.backendstack.controller;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.CommonDtos.LegacyErrorResponse;
import com.example.backendstack.dto.CourseDtos.CourseResponse;
import com.example.backendstack.dto.CourseDtos.CreateCourseRequest;
import com.example.backendstack.dto.CourseDtos.UpdateCourseRequest;
import com.example.backendstack.service.CourseService;
import com.example.backendstack.util.ValidationUtil;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Course CRUD endpoints matching {@code /api/courses}.
 */
@RestController
@RequestMapping("/api/courses")
@RequiredArgsConstructor
public class CourseController {

    private final CourseService courseService;

    @GetMapping
    public ResponseEntity<List<CourseResponse>> getCourses() {
        return ResponseEntity.ok(courseService.getCourses());
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getCourseById(@PathVariable String id) {
        UUID uuid = ValidationUtil.parseUuid(id);
        if (uuid == null) {
            return ResponseEntity.badRequest().body(new LegacyErrorResponse("Invalid course ID"));
        }
        return courseService.getCourseById(uuid)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(404).body(new LegacyErrorResponse("Course not found")));
    }

    @PostMapping
    @PreAuthorize("@perm.has('courses')")
    public ResponseEntity<?> createCourse(@RequestBody(required = false) CreateCourseRequest request) {
        String invalid = validateCreate(request);
        if (invalid != null) {
            return ResponseEntity.badRequest().body(new LegacyErrorResponse(invalid));
        }
        return ResponseEntity.ok(courseService.createCourse(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('courses')")
    public ResponseEntity<?> updateCourse(
            @PathVariable String id,
            @RequestBody(required = false) UpdateCourseRequest request
    ) {
        UUID uuid = ValidationUtil.parseUuid(id);
        if (uuid == null) {
            return ResponseEntity.badRequest().body(new LegacyErrorResponse("Invalid course ID"));
        }
        String invalid = validateUpdate(request);
        if (invalid != null) {
            return ResponseEntity.badRequest().body(new LegacyErrorResponse(invalid));
        }
        return ResponseEntity.ok(courseService.updateCourse(uuid, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('courses')")
    public ResponseEntity<?> deleteCourse(@PathVariable String id) {
        UUID uuid = ValidationUtil.parseUuid(id);
        if (uuid == null) {
            return ResponseEntity.badRequest().body(new LegacyErrorResponse("Invalid course ID"));
        }
        return ResponseEntity.ok(courseService.deleteCourse(uuid));
    }

    private static String validateCreate(CreateCourseRequest req) {
        if (req == null) {
            return "Invalid course payload.";
        }
        if (req.title() == null || req.title().trim().isEmpty() || req.title().length() > 255) {
            return req.title() == null || req.title().trim().isEmpty()
                    ? "Course title is required." : "Invalid course title.";
        }
        return validateOptionalFields(req.price(), req.durationHours(), req.level(), req.thumbnailUrl());
    }

    private static String validateUpdate(UpdateCourseRequest req) {
        if (req == null) {
            return "Invalid course payload.";
        }
        if (req.title() != null && (req.title().trim().isEmpty() || req.title().length() > 255)) {
            return "Invalid course title.";
        }
        return validateOptionalFields(req.price(), req.durationHours(), req.level(), req.thumbnailUrl());
    }

    private static String validateOptionalFields(
            BigDecimal price,
            BigDecimal durationHours,
            String level,
            String thumbnailUrl
    ) {
        if (price != null && price.compareTo(BigDecimal.ZERO) < 0) {
            return "Invalid course price.";
        }
        if (durationHours != null && durationHours.compareTo(BigDecimal.ZERO) < 0) {
            return "Invalid course duration.";
        }
        if (level != null && level.length() > 50) {
            return "Invalid course level.";
        }
        if (thumbnailUrl != null && !thumbnailUrl.isEmpty()
                && (thumbnailUrl.length() > 1000
                || (!thumbnailUrl.startsWith("/") && !thumbnailUrl.toLowerCase().startsWith("https://")))) {
            return "Invalid thumbnail URL.";
        }
        return null;
    }
}
