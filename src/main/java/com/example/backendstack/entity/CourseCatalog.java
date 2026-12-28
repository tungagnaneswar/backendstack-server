package com.example.backendstack.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Public URL slug and display metadata mapped to {@code public.course_catalog}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "course_catalog")
public class CourseCatalog {

    @Id
    @Column(name = "course_id", nullable = false, columnDefinition = "uuid")
    private UUID courseId;

    @Column(name = "slug", nullable = false, unique = true)
    private String slug;

    @Column(name = "position", nullable = false)
    private Integer position;

    @Column(name = "level_label")
    private String levelLabel;

    @Column(name = "icon")
    private String icon;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "tags", nullable = false, columnDefinition = "text[]")
    private List<String> tags = List.of();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
