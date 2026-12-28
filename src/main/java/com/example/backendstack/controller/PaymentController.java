package com.example.backendstack.controller;

import lombok.RequiredArgsConstructor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.backendstack.constants.ContentConstants;
import com.example.backendstack.constants.SecurityConstants;
import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.dto.PaymentDtos.CancelSubscriptionResponse;
import com.example.backendstack.dto.PaymentDtos.CreateOrderRequest;
import com.example.backendstack.dto.PaymentDtos.OrderCreatedResponse;
import com.example.backendstack.dto.PaymentDtos.PlanResponse;
import com.example.backendstack.dto.PaymentDtos.RevenueStatsResponse;
import com.example.backendstack.dto.PaymentDtos.VerifyPaymentRequest;
import com.example.backendstack.dto.PaymentDtos.VerifyPaymentResponse;
import com.example.backendstack.dto.PaymentDtos.WebhookAckResponse;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.service.PaymentService;
import com.example.backendstack.util.ValidationUtil;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Subscription, Razorpay checkout, raw-body webhook, and billing administration endpoints
 * under {@code /api/payments}.
 */
@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;

    @GetMapping("/plans")
    public ApiResponse.SuccessPayload<List<PlanResponse>> getPlans() {
        return ApiResponse.ok(paymentService.getPlans());
    }

    @PostMapping("/webhook")
    public ResponseEntity<?> webhook(
            @RequestBody(required = false) byte[] rawBody,
            @RequestHeader(value = SecurityConstants.WEBHOOK_SIGNATURE_HEADER, required = false) String signature
    ) {
        if (!paymentService.verifyWebhookSignature(rawBody, signature)) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Invalid webhook signature."));
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Invalid webhook payload."));
        }
        String event = root.path("event").asText("");
        JsonNode payload = root.path("payload");
        WebhookAckResponse ack = paymentService.handleWebhook(event, payload);
        return ResponseEntity.ok(ack);
    }

    @PostMapping("/orders")
    public ResponseEntity<ApiResponse.SuccessPayload<OrderCreatedResponse>> createOrder(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) CreateOrderRequest request
    ) {
        UUID planId = ValidationUtil.parseUuid(request != null ? request.planId() : null);
        if (planId == null) {
            throw ApiException.badRequest("planId must be a valid UUID.");
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(paymentService.createOrder(user.id(), planId)));
    }

    @PostMapping("/verify")
    public ApiResponse.SuccessPayload<VerifyPaymentResponse> verifyPayment(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) VerifyPaymentRequest request
    ) {
        if (request == null || request.razorpayOrderId() == null || request.razorpayOrderId().isEmpty()) {
            throw ApiException.badRequest("razorpayOrderId is required.");
        }
        if (request.razorpayPaymentId() == null || request.razorpayPaymentId().isEmpty()) {
            throw ApiException.badRequest("razorpayPaymentId is required.");
        }
        if (request.razorpaySignature() == null || request.razorpaySignature().isEmpty()) {
            throw ApiException.badRequest("razorpaySignature is required.");
        }
        return ApiResponse.ok(paymentService.verifyAndActivate(user.id(), request));
    }

    @GetMapping("/subscriptions/me")
    public ApiResponse.SuccessPayload<Map<String, Object>> getMySubscription(
            @AuthenticationPrincipal UserPrincipal user
    ) {
        return ApiResponse.ok(paymentService.getMySubscription(user.id()));
    }

    @GetMapping("/history")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> getMyPaymentHistory(
            @AuthenticationPrincipal UserPrincipal user
    ) {
        return ApiResponse.ok(paymentService.getMyPaymentHistory(user.id()));
    }

    @DeleteMapping("/subscriptions/{subscriptionId}")
    public ApiResponse.SuccessPayload<CancelSubscriptionResponse> cancelSubscription(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable String subscriptionId
    ) {
        UUID uuid = ValidationUtil.parseUuid(subscriptionId);
        if (uuid == null) {
            throw ApiException.badRequest("subscriptionId must be a valid UUID.");
        }
        return ApiResponse.ok(paymentService.cancelSubscription(user.id(), uuid));
    }

    @GetMapping("/admin/all")
    @PreAuthorize("@perm.has('billing')")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> adminGetAllPayments(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int offset
    ) {
        if (status != null && !status.isEmpty() && !ContentConstants.VALID_PAYMENT_STATUSES.contains(status)) {
            throw ApiException.badRequest("Invalid status. Must be one of: created, paid, failed, refunded.");
        }
        if (limit < 1 || limit > 200) {
            throw ApiException.badRequest("limit must be a number between 1 and 200.");
        }
        if (offset < 0) {
            throw ApiException.badRequest("offset must be a non-negative number.");
        }
        String filterStatus = (status == null || status.isEmpty()) ? null : status;
        return ApiResponse.ok(paymentService.adminGetAllPayments(filterStatus, limit, offset));
    }

    @GetMapping("/admin/stats")
    @PreAuthorize("@perm.has('billing')")
    public ApiResponse.SuccessPayload<RevenueStatsResponse> adminGetRevenueStats() {
        return ApiResponse.ok(paymentService.adminGetRevenueStats());
    }
}
