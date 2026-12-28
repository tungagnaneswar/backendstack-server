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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;

/**
 * Account record mapped to {@code public.users}.
 *
 * <p>Note: {@code password} is intentionally omitted from the runtime entity because
 * {@code backendstack_app} has no SELECT privilege on {@code users.password}; credential
 * checks run strictly through {@code bs.*} functions.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "name", length = 255)
    private String name;

    @Column(name = "role", nullable = false, length = 50)
    private String role = "user";

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "permissions", nullable = false, columnDefinition = "text[]")
    private List<String> permissions = List.of();

    @Column(name = "suspended", nullable = false)
    private Boolean suspended = false;

    @Column(name = "access_version", nullable = false)
    private Integer accessVersion = 0;

    @Column(name = "created_at")
    private Instant createdAt;
}
