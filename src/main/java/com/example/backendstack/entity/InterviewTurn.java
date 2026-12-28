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
 * Single question/answer turn within an interview session mapped to {@code public.interview_turns}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "interview_turns")
public class InterviewTurn {

    @EmbeddedId
    private Id id;

    @Column(name = "question", nullable = false)
    private String question;

    @Column(name = "answer")
    private String answer;

    @Column(name = "score")
    private Integer score;

    @Column(name = "feedback")
    private String feedback;

    @Column(name = "source", nullable = false)
    private String source;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private static final long serialVersionUID = 1L;
        @Column(name = "session_id", nullable = false, columnDefinition = "uuid")
        private UUID sessionId;

        @Column(name = "position", nullable = false)
        private Integer position;
}
}
