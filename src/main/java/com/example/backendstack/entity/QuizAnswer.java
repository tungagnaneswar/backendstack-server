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
 * Selected option for a question in a quiz attempt mapped to {@code public.quiz_answers}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "quiz_answers")
public class QuizAnswer {

    @EmbeddedId
    private Id id;

    @Column(name = "quiz_id", nullable = false, columnDefinition = "uuid")
    private UUID quizId;

    @Column(name = "selected_index", nullable = false)
    private Integer selectedIndex;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private static final long serialVersionUID = 1L;
        @Column(name = "attempt_id", nullable = false, columnDefinition = "uuid")
        private UUID attemptId;

        @Column(name = "position", nullable = false)
        private Integer position;
}
}
