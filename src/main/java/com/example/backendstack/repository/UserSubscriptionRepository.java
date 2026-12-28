package com.example.backendstack.repository;

import com.example.backendstack.entity.UserSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link UserSubscription} under PostgreSQL RLS.
 */
@Repository
public interface UserSubscriptionRepository extends JpaRepository<UserSubscription, UUID> {

    @Modifying
    @Query("UPDATE UserSubscription s SET s.status = 'expired', s.updatedAt = :now WHERE s.userId = :userId AND s.status = 'active'")
    int expireActiveForUser(@Param("userId") Integer userId, @Param("now") Instant now);

    Optional<UserSubscription> findByIdAndUserIdAndStatus(UUID id, Integer userId, String status);

    @Query("""
            SELECT new map(
              s.id AS id,
              s.userId AS user_id,
              s.planId AS plan_id,
              s.paymentId AS payment_id,
              s.status AS status,
              s.startedAt AS started_at,
              s.expiresAt AS expires_at,
              s.cancelledAt AS cancelled_at,
              s.createdAt AS created_at,
              s.updatedAt AS updated_at,
              p.name AS plan_name,
              p.displayName AS display_name,
              p.features AS features,
              p.priceInr AS price_inr,
              p.durationDays AS duration_days
            )
            FROM UserSubscription s
            JOIN SubscriptionPlan p ON p.id = s.planId
            WHERE s.userId = :userId AND s.status = 'active' AND s.expiresAt > :now
            ORDER BY s.createdAt DESC
            """)
    java.util.List<Map<String, Object>> findActiveSubscriptionDetails(
            @Param("userId") Integer userId,
            @Param("now") Instant now
    );
}
