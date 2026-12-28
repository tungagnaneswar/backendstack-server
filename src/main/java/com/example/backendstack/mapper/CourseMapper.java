package com.example.backendstack.mapper;

import com.example.backendstack.dto.CourseDtos.CourseResponse;
import com.example.backendstack.entity.Course;
import org.springframework.stereotype.Component;

/**
 * Maps {@link Course} entities to {@link CourseResponse} DTOs.
 */
@Component
public class CourseMapper {

    public CourseResponse toResponse(Course course) {
        return new CourseResponse(
                course.getId(),
                course.getTitle(),
                course.getDescription(),
                course.getPrice(),
                course.getThumbnailUrl(),
                course.getDurationHours(),
                course.getLevel(),
                course.getIsPublished(),
                course.getCreatedAt(),
                course.getUpdatedAt(),
                course.getDeletedAt()
        );
    }
}
