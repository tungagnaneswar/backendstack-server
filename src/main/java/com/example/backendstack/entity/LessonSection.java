package com.example.backendstack.entity;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.UUID;

/**
 * Ordered Markdown section within a lesson, mapped to {@code public.lesson_sections}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "lesson_sections")
public class LessonSection {

    @EmbeddedId
    private Id id;

    @Column(name = "position", nullable = false)
    private Integer position;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "content", nullable = false)
    private String content;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private static final long serialVersionUID = 1L;
        @Column(name = "lesson_id", nullable = false, columnDefinition = "uuid")
        private UUID lessonId;

        @Column(name = "anchor", nullable = false)
        private String anchor;
}
}
