package com.example.backendstack.repository;

import com.example.backendstack.entity.SubscriptionPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link SubscriptionPlan}.
 */
@Repository
public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, UUID> {

    List<SubscriptionPlan> findByIsActiveTrueOrderByPriceInrAsc();

    Optional<SubscriptionPlan> findByIdAndIsActiveTrue(UUID id);
}
