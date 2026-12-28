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
import java.util.Map;

/**
 * Editorial article mapped to {@code public.articles}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "articles")
public class Article {

    @Id
    @Column(name = "slug", nullable = false)
    private String slug;

    @Column(name = "position", nullable = false)
    private Integer position = 1;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "excerpt", nullable = false)
    private String excerpt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "author", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> author = Map.of();

    @Column(name = "read_time", nullable = false)
    private String readTime;

    @Column(name = "cover_image")
    private String coverImage;

    @Column(name = "cover_theme", nullable = false)
    private String coverTheme;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "tags", nullable = false, columnDefinition = "text[]")
    private List<String> tags = List.of();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "sections", nullable = false, columnDefinition = "jsonb")
    private List<Map<String, Object>> sections = List.of();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> metadata = Map.of();

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
