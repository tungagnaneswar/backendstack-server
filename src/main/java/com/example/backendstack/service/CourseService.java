package com.example.backendstack.service;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.CourseDtos.CourseResponse;
import com.example.backendstack.dto.CourseDtos.CreateCourseRequest;
import com.example.backendstack.dto.CourseDtos.UpdateCourseRequest;
import com.example.backendstack.entity.Course;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.mapper.CourseMapper;
import com.example.backendstack.repository.CourseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Business logic for {@code /api/courses} CRUD operations backed by Spring Data JPA.
 */
@Service
@RequiredArgsConstructor
public class CourseService {

    private final CourseRepository courseRepository;
    private final CourseMapper courseMapper;

    @Transactional(readOnly = true)
    public List<CourseResponse> getCourses() {
        return courseRepository.findByIsPublishedTrueAndDeletedAtIsNullOrderByCreatedAtDesc().stream()
                .map(courseMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<CourseResponse> getCourseById(UUID id) {
        return courseRepository.findByIdAndIsPublishedTrueAndDeletedAtIsNull(id)
                .map(courseMapper::toResponse);
    }

    @Transactional
    public CourseResponse createCourse(CreateCourseRequest request) {
        Course course = new Course();
        course.setTitle(request.title().trim());
        course.setDescription(request.description());
        course.setPrice(request.price() != null ? request.price() : BigDecimal.ZERO);
        course.setThumbnailUrl(request.thumbnailUrl());
        course.setDurationHours(request.durationHours());
        course.setLevel(request.level() != null ? request.level() : "beginner");
        course.setIsPublished(false);

        return courseMapper.toResponse(courseRepository.save(course));
    }

    @Transactional
    public CourseResponse updateCourse(UUID id, UpdateCourseRequest request) {
        boolean anyUpdate = request.title() != null || request.description() != null
                || request.price() != null || request.thumbnailUrl() != null
                || request.durationHours() != null || request.level() != null
                || request.isPublished() != null;
        if (!anyUpdate) {
            throw ApiException.badRequest("No valid fields to update.");
        }

        Course course = courseRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> ApiException.notFound("Course not found"));

        if (request.title() != null) {
            course.setTitle(request.title().trim());
        }
        if (request.description() != null) {
            course.setDescription(request.description());
        }
        if (request.price() != null) {
            course.setPrice(request.price());
        }
        if (request.thumbnailUrl() != null) {
            course.setThumbnailUrl(request.thumbnailUrl());
        }
        if (request.durationHours() != null) {
            course.setDurationHours(request.durationHours());
        }
        if (request.level() != null) {
            course.setLevel(request.level());
        }
        if (request.isPublished() != null) {
            course.setIsPublished(request.isPublished());
        }

        return courseMapper.toResponse(courseRepository.save(course));
    }

    @Transactional
    public CourseResponse deleteCourse(UUID id) {
        Course course = courseRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> ApiException.notFound("Course not found"));
        course.setDeletedAt(Instant.now());
        course.setIsPublished(false);
        return courseMapper.toResponse(courseRepository.save(course));
    }
}
