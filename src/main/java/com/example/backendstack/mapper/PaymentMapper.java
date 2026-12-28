package com.example.backendstack.mapper;

import com.example.backendstack.dto.PaymentDtos.PaymentStatusSummary;
import com.example.backendstack.dto.PaymentDtos.PlanResponse;
import com.example.backendstack.dto.PaymentDtos.SubscriptionResponse;
import com.example.backendstack.entity.Payment;
import com.example.backendstack.entity.SubscriptionPlan;
import com.example.backendstack.entity.UserSubscription;
import org.springframework.stereotype.Component;

/**
 * Maps {@link SubscriptionPlan}, {@link Payment}, and {@link UserSubscription} JPA entities to DTOs.
 */
@Component
public class PaymentMapper {

    public PlanResponse toPlanResponse(SubscriptionPlan plan) {
        return new PlanResponse(
                plan.getId(),
                plan.getName(),
                plan.getDisplayName(),
                plan.getDescription(),
                plan.getPriceInr(),
                plan.getDurationDays(),
                plan.getFeatures()
        );
    }

    public PaymentStatusSummary toPaymentStatusSummary(Payment payment) {
        return new PaymentStatusSummary(payment.getId(), payment.getStatus());
    }

    public SubscriptionResponse toSubscriptionResponse(UserSubscription subscription) {
        return new SubscriptionResponse(
                subscription.getId(),
                subscription.getUserId(),
                subscription.getPlanId(),
                subscription.getPaymentId(),
                subscription.getStatus(),
                subscription.getStartedAt(),
                subscription.getExpiresAt(),
                subscription.getCancelledAt(),
                subscription.getCreatedAt(),
                subscription.getUpdatedAt()
        );
    }
}
