package com.example.backendstack.repository;

import com.example.backendstack.entity.Payment;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Payment} under PostgreSQL RLS.
 */
@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByRazorpayOrderIdAndUserId(String razorpayOrderId, Integer userId);

    Optional<Payment> findByRazorpayOrderId(String razorpayOrderId);

    @Query("""
            SELECT new map(
              p.id AS id,
              p.razorpayOrderId AS razorpay_order_id,
              p.razorpayPaymentId AS razorpay_payment_id,
              p.amountInr AS amount_inr,
              p.currency AS currency,
              p.status AS status,
              p.failureReason AS failure_reason,
              p.createdAt AS created_at,
              sp.displayName AS plan_name
            )
            FROM Payment p
            JOIN SubscriptionPlan sp ON sp.id = p.planId
            WHERE p.userId = :userId
            ORDER BY p.createdAt DESC
            """)
    List<Map<String, Object>> findHistoryByUserId(@Param("userId") Integer userId);

    @Query("""
            SELECT new map(
              p.id AS id,
              p.razorpayOrderId AS razorpay_order_id,
              p.razorpayPaymentId AS razorpay_payment_id,
              p.amountInr AS amount_inr,
              p.currency AS currency,
              p.status AS status,
              p.failureReason AS failure_reason,
              p.createdAt AS created_at,
              u.email AS user_email,
              u.name AS user_name,
              sp.displayName AS plan_name
            )
            FROM Payment p
            JOIN User u ON u.id = p.userId
            JOIN SubscriptionPlan sp ON sp.id = p.planId
            WHERE (:status IS NULL OR p.status = :status)
            ORDER BY p.createdAt DESC
            """)
    List<Map<String, Object>> findAdminPayments(@Param("status") String status, Pageable pageable);
}
