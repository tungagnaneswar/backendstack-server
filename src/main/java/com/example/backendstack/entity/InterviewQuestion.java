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
 * Interview reader or voice-practice prompt mapped to {@code public.interview_questions}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "interview_questions")
public class InterviewQuestion {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "category", nullable = false)
    private String category;

    @Column(name = "question", nullable = false)
    private String question;

    @Column(name = "answer", nullable = false)
    private String answer;

    @Column(name = "example")
    private String example;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "voice_points", nullable = false, columnDefinition = "text[]")
    private List<String> voicePoints = List.of();

    @Column(name = "position", nullable = false)
    private Integer position = 1;

    @Column(name = "is_published", nullable = false)
    private Boolean isPublished = false;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
