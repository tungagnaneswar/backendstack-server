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
import java.time.Instant;
import java.util.UUID;

/**
 * Badge awarded to a learner, mapped to {@code public.user_badges}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "user_badges")
public class UserBadge {

    @EmbeddedId
    private Id id;

    @Column(name = "awarded_at", nullable = false)
    private Instant awardedAt;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private static final long serialVersionUID = 1L;
        @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
        private UUID userId;

        @Column(name = "badge_code", nullable = false)
        private String badgeCode;
}
}
