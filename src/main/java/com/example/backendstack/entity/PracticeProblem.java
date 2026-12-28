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

/**
 * Practice problem metadata mapped to {@code public.practice_problems}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "practice_problems")
public class PracticeProblem {

    @Id
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "track_slug", nullable = false)
    private String trackSlug;

    @Column(name = "position", nullable = false)
    private Integer position;

    @Column(name = "company", nullable = false)
    private String company;

    @Column(name = "company_url", nullable = false)
    private String companyUrl;

    @Column(name = "resource_url", nullable = false)
    private String resourceUrl;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "topics", nullable = false, columnDefinition = "text[]")
    private List<String> topics = List.of();

    @Column(name = "is_published", nullable = false)
    private Boolean isPublished = false;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
