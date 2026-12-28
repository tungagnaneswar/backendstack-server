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

/**
 * Test case or SQL fixture for a problem revision mapped to {@code public.practice_cases}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "practice_cases")
public class PracticeCase {

    @EmbeddedId
    private Id id;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "input", nullable = false)
    private String input;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "expected", nullable = false, columnDefinition = "jsonb")
    private Object expected;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private static final long serialVersionUID = 1L;
        @Column(name = "problem_id", nullable = false)
        private String problemId;

        @Column(name = "revision", nullable = false)
        private Integer revision;

        @Column(name = "position", nullable = false)
        private Integer position;
}
}
