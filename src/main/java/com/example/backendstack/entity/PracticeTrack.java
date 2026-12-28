package com.example.backendstack.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Practice track category mapped to {@code public.practice_tracks}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "practice_tracks")
public class PracticeTrack {

    @Id
    @Column(name = "slug", nullable = false)
    private String slug;

    @Column(name = "label", nullable = false, unique = true)
    private String label;

    @Column(name = "position", nullable = false, unique = true)
    private Integer position;
}
