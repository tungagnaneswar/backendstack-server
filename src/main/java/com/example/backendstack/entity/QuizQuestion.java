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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serializable;
import java.util.List;
import java.util.UUID;

/**
 * Multiple-choice quiz question mapped to {@code public.quiz_questions}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "quiz_questions")
public class QuizQuestion {

    @EmbeddedId
    private Id id;

    @Column(name = "prompt", nullable = false)
    private String prompt;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "options", nullable = false, columnDefinition = "text[]")
    private List<String> options = List.of();

    @Column(name = "correct_index", nullable = false)
    private Integer correctIndex;

    @Column(name = "explanation")
    private String explanation;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private static final long serialVersionUID = 1L;
        @Column(name = "quiz_id", nullable = false, columnDefinition = "uuid")
        private UUID quizId;

        @Column(name = "position", nullable = false)
        private Integer position;
}
}
