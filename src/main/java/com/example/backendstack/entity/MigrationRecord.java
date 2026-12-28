package com.example.backendstack.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Tracks executed SQL migration filenames in {@code public._migrations}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "_migrations")
public class MigrationRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "filename", nullable = false, unique = true)
    private String filename;

    @Column(name = "run_at", nullable = false)
    private Instant runAt;
}
