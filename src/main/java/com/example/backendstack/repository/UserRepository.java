package com.example.backendstack.repository;

import com.example.backendstack.entity.User;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link User} and PostgreSQL {@code bs.*} security functions.
 */
@Repository
public interface UserRepository extends JpaRepository<User, UUID> {

    @Query(value = "SELECT id, email, name, role, permissions, suspended, access_version, created_at, email_verified, email_verified_at "
            + "FROM public.users WHERE id = bs.actor() AND NOT suspended", nativeQuery = true)
    Optional<User> findCurrentActor();

    @Query(value = "SELECT id, email, name, role, permissions, suspended, access_version, created_at, email_verified, email_verified_at "
            + "FROM public.users ORDER BY id DESC LIMIT 51", nativeQuery = true)
    List<User> findFirstAccessPage();

    @Query(value = "SELECT id, email, name, role, permissions, suspended, access_version, created_at, email_verified, email_verified_at "
            + "FROM public.users WHERE id < :before ORDER BY id DESC LIMIT 51", nativeQuery = true)
    List<User> findAccessPageBefore(@Param("before") UUID before);

    List<User> findByOrderByIdDesc(Pageable pageable);

    @Modifying
    @Query("UPDATE User u SET u.name = :name WHERE u.id = :userId")
    int updateDisplayName(@Param("userId") UUID userId, @Param("name") String name);

    @Query(value = "SELECT bs.set_access(:targetId, :version, :role, CAST(:grants AS text[]), :suspended)", nativeQuery = true)
    Boolean setAccess(
            @Param("targetId") UUID targetId,
            @Param("version") int version,
            @Param("role") String role,
            @Param("grants") String[] grants,
            @Param("suspended") boolean suspended
    );

    @Query(value = "SELECT bs.password_hash()", nativeQuery = true)
    Optional<String> findCurrentPasswordHash();

    @Query(value = "SELECT bs.change_password(:previous, :replacement)", nativeQuery = true)
    Boolean changePassword(@Param("previous") String previous, @Param("replacement") String replacement);

    @Query(value = "SELECT * FROM bs.learning_report()", nativeQuery = true)
    List<Map<String, Object>> findLearningReport();

    @Query(value = "SELECT * FROM bs.lesson_report()", nativeQuery = true)
    List<Map<String, Object>> findLessonReport();

    @Query(value = "SELECT * FROM bs.analytics()", nativeQuery = true)
    List<Map<String, Object>> findAnalytics();
}
