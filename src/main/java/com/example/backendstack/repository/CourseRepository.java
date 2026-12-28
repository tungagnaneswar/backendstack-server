package com.example.backendstack.repository;

import com.example.backendstack.entity.Course;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Course} under PostgreSQL RLS.
 */
@Repository
public interface CourseRepository extends JpaRepository<Course, UUID> {

    List<Course> findByIsPublishedTrueAndDeletedAtIsNullOrderByCreatedAtDesc();

    Optional<Course> findByIdAndIsPublishedTrueAndDeletedAtIsNull(UUID id);

    Optional<Course> findByIdAndDeletedAtIsNull(UUID id);
}
