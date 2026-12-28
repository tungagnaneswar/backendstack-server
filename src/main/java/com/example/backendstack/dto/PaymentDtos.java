package com.example.backendstack.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Typed request and response DTOs for Razorpay orders, verification, subscriptions, and billing reports.
 */
public final class PaymentDtos {

    private PaymentDtos() {
    }

    public record CreateOrderRequest(String planId) {
    }

    public record VerifyPaymentRequest(
            String razorpayOrderId,
            String razorpayPaymentId,
            String razorpaySignature
    ) {
    }

    public record OrderCreatedResponse(
            String orderId,
            long amount,
            String currency,
            String keyId,
            UUID paymentId
    ) {
    }

    public record PlanResponse(
            UUID id,
            String name,
            @JsonProperty("display_name") String displayName,
            String description,
            @JsonProperty("price_inr") BigDecimal priceInr,
            @JsonProperty("duration_days") int durationDays,
            Object features
    ) {
    }

    public record PaymentStatusSummary(UUID id, String status) {
    }

    public record SubscriptionResponse(
            UUID id,
            @JsonProperty("user_id") UUID userId,
            @JsonProperty("plan_id") UUID planId,
            @JsonProperty("payment_id") UUID paymentId,
            String status,
            @JsonProperty("started_at") Instant startedAt,
            @JsonProperty("expires_at") Instant expiresAt,
            @JsonProperty("cancelled_at") Instant cancelledAt,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt
    ) {
    }

    public record VerifyPaymentResponse(
            String message,
            SubscriptionResponse subscription,
            PaymentStatusSummary payment
    ) {
    }

    public record CancelSubscriptionResponse(String message, SubscriptionResponse subscription) {
    }

    public record RevenueStatsResponse(
            @JsonProperty("total_paid_orders") int totalPaidOrders,
            @JsonProperty("total_revenue_inr") BigDecimal totalRevenueInr,
            @JsonProperty("total_failed_orders") int totalFailedOrders,
            @JsonProperty("total_pending_orders") int totalPendingOrders,
            @JsonProperty("this_month_orders") int thisMonthOrders,
            @JsonProperty("this_month_revenue_inr") BigDecimal thisMonthRevenueInr
    ) {
    }

    public record WebhookAckResponse(boolean received, boolean handled, String event) {
    }
}
