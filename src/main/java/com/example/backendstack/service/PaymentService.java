package com.example.backendstack.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.example.backendstack.config.AppProperties;
import com.example.backendstack.dto.PaymentDtos.CancelSubscriptionResponse;
import com.example.backendstack.dto.PaymentDtos.OrderCreatedResponse;
import com.example.backendstack.dto.PaymentDtos.PlanResponse;
import com.example.backendstack.dto.PaymentDtos.RevenueStatsResponse;
import com.example.backendstack.dto.PaymentDtos.VerifyPaymentRequest;
import com.example.backendstack.dto.PaymentDtos.VerifyPaymentResponse;
import com.example.backendstack.dto.PaymentDtos.WebhookAckResponse;
import com.example.backendstack.entity.Payment;
import com.example.backendstack.entity.SubscriptionPlan;
import com.example.backendstack.entity.UserSubscription;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.mapper.PaymentMapper;
import com.example.backendstack.repository.PaymentRepository;
import com.example.backendstack.repository.SubscriptionPlanRepository;
import com.example.backendstack.repository.UserSubscriptionRepository;
import com.example.backendstack.util.CryptoUtil;
import com.example.backendstack.security.SessionContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Business logic for subscription plans, Razorpay order creation, constant-time HMAC signature
 * verification, webhook handling, and billing reports via Spring Data JPA.
 */
@Service
public class PaymentService {

    private static final Pattern HEX_64_RX = Pattern.compile("^[0-9a-f]{64}$");

    private final SubscriptionPlanRepository planRepository;
    private final PaymentRepository paymentRepository;
    private final UserSubscriptionRepository subscriptionRepository;
    private final PaymentMapper paymentMapper;
    private final RazorpayClientService razorpayClient;
    private final TransactionTemplate txTemplate;
    private final AppProperties properties;

    public PaymentService(
            SubscriptionPlanRepository planRepository,
            PaymentRepository paymentRepository,
            UserSubscriptionRepository subscriptionRepository,
            PaymentMapper paymentMapper,
            RazorpayClientService razorpayClient,
            PlatformTransactionManager transactionManager,
            AppProperties properties
    ) {
        this.planRepository = planRepository;
        this.paymentRepository = paymentRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.paymentMapper = paymentMapper;
        this.razorpayClient = razorpayClient;
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public List<PlanResponse> getPlans() {
        return planRepository.findByIsActiveTrueOrderByPriceInrAsc().stream()
                .map(paymentMapper::toPlanResponse)
                .toList();
    }

    public OrderCreatedResponse createOrder(int userId, UUID planId) {
        SubscriptionPlan plan = planRepository.findByIdAndIsActiveTrue(planId)
                .orElseThrow(() -> ApiException.notFound("Subscription plan not found or inactive."));

        BigDecimal priceInr = plan.getPriceInr();
        long amountPaise = priceInr.multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValue();
        String receipt = "receipt_" + String.valueOf(userId).substring(0, Math.min(8, String.valueOf(userId).length()))
                + "_" + System.currentTimeMillis();

        // Provider network call stays outside DB transaction.
        JsonNode order = razorpayClient.createOrder(amountPaise, receipt, Map.of(
                "user_id", String.valueOf(userId),
                "plan_id", planId.toString(),
                "plan_name", plan.getName()
        ));
        String orderId = order.path("id").asText();
        long orderAmount = order.path("amount").asLong(amountPaise);
        String currency = order.path("currency").asText("INR");

        Payment saved = txTemplate.execute(status -> {
            Payment payment = new Payment();
            payment.setUserId(userId);
            payment.setPlanId(planId);
            payment.setRazorpayOrderId(orderId);
            payment.setAmountInr(priceInr);
            payment.setCurrency("INR");
            payment.setStatus("created");
            return paymentRepository.save(payment);
        });
        if (saved == null) {
            throw ApiException.serviceUnavailable("Failed to record payment order.");
        }

        return new OrderCreatedResponse(orderId, orderAmount, currency, properties.razorpay().keyId(), saved.getId());
    }

    @Transactional
    public VerifyPaymentResponse verifyAndActivate(int userId, VerifyPaymentRequest request) {
        if (!razorpayClient.isConfigured()) {
            throw ApiException.serviceUnavailable("Payment gateway not configured.");
        }
        String expectedSig = CryptoUtil.hmacSha256Hex(
                properties.razorpay().keySecret(),
                (request.razorpayOrderId() + "|" + request.razorpayPaymentId()).getBytes(StandardCharsets.UTF_8)
        );
        if (request.razorpaySignature() == null || !HEX_64_RX.matcher(request.razorpaySignature()).matches()
                || !MessageDigest.isEqual(
                        expectedSig.getBytes(StandardCharsets.UTF_8),
                        request.razorpaySignature().getBytes(StandardCharsets.UTF_8))) {
            throw ApiException.badRequest("Payment verification failed. Invalid signature.");
        }

        Payment payment = paymentRepository.findByRazorpayOrderIdAndUserId(request.razorpayOrderId(), userId)
                .orElseThrow(() -> ApiException.notFound("Payment record not found."));

        if ("paid".equals(payment.getStatus())) {
            throw ApiException.conflict("Payment already processed.");
        }

        SubscriptionPlan plan = planRepository.findByIdAndIsActiveTrue(payment.getPlanId())
                .orElseThrow(() -> ApiException.notFound("Associated plan not found."));

        payment.setRazorpayPaymentId(request.razorpayPaymentId());
        payment.setRazorpaySignature(request.razorpaySignature());
        payment.setStatus("paid");
        Payment updatedPayment = paymentRepository.save(payment);

        Instant now = Instant.now();
        subscriptionRepository.expireActiveForUser(userId, now);

        UserSubscription sub = new UserSubscription();
        sub.setUserId(userId);
        sub.setPlanId(plan.getId());
        sub.setPaymentId(updatedPayment.getId());
        sub.setStatus("active");
        sub.setExpiresAt(now.plus(plan.getDurationDays(), ChronoUnit.DAYS));
        UserSubscription savedSub = subscriptionRepository.save(sub);

        return new VerifyPaymentResponse(
                "Payment verified. Subscription activated.",
                paymentMapper.toSubscriptionResponse(savedSub),
                paymentMapper.toPaymentStatusSummary(updatedPayment)
        );
    }

    public boolean verifyWebhookSignature(byte[] rawBody, String signatureHeader) {
        String webhookSecret = properties.razorpay().webhookSecret();
        if (webhookSecret == null || webhookSecret.isBlank() || rawBody == null) {
            throw ApiException.serviceUnavailable("Webhook unavailable.");
        }
        if (signatureHeader == null || !HEX_64_RX.matcher(signatureHeader).matches()) {
            return false;
        }
        byte[] expectedDigest = CryptoUtil.hmacSha256(webhookSecret, rawBody);
        byte[] providedDigest = CryptoUtil.parseHex(signatureHeader);
        return MessageDigest.isEqual(expectedDigest, providedDigest);
    }

    public WebhookAckResponse handleWebhook(String event, JsonNode payload) {
        JsonNode paymentEntity = payload != null ? payload.path("payment").path("entity") : null;
        String razorpayPaymentId = paymentEntity != null ? paymentEntity.path("id").asText(null) : null;
        String razorpayOrderId = paymentEntity != null ? paymentEntity.path("order_id").asText(null) : null;

        if (razorpayOrderId == null || razorpayOrderId.isBlank()) {
            return new WebhookAckResponse(true, false, event != null ? event : "");
        }

        return SessionContext.runWithVerifiedWebhook(() -> txTemplate.execute(status -> {
            if ("payment.captured".equals(event)) {
                Payment payment = paymentRepository.findByRazorpayOrderId(razorpayOrderId).orElse(null);
                if (payment == null || "paid".equals(payment.getStatus())) {
                    return new WebhookAckResponse(true, true, event);
                }

                SubscriptionPlan plan = planRepository.findByIdAndIsActiveTrue(payment.getPlanId())
                        .orElseThrow(() -> ApiException.notFound("Associated plan not found."));

                payment.setRazorpayPaymentId(razorpayPaymentId);
                payment.setStatus("paid");
                paymentRepository.save(payment);

                Instant now = Instant.now();
                subscriptionRepository.expireActiveForUser(payment.getUserId(), now);

                UserSubscription sub = new UserSubscription();
                sub.setUserId(payment.getUserId());
                sub.setPlanId(plan.getId());
                sub.setPaymentId(payment.getId());
                sub.setStatus("active");
                sub.setExpiresAt(now.plus(plan.getDurationDays(), ChronoUnit.DAYS));
                subscriptionRepository.save(sub);

                return new WebhookAckResponse(true, true, event);
            }

            if ("payment.failed".equals(event)) {
                String failureReason = paymentEntity.path("error_description").asText("Payment failed");
                paymentRepository.findByRazorpayOrderId(razorpayOrderId).ifPresent(payment -> {
                    if ("created".equals(payment.getStatus())) {
                        payment.setStatus("failed");
                        payment.setFailureReason(failureReason);
                        paymentRepository.save(payment);
                    }
                });
                return new WebhookAckResponse(true, true, event);
            }

            return new WebhookAckResponse(true, false, event);
        }));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getMySubscription(int userId) {
        List<Map<String, Object>> active = subscriptionRepository.findActiveSubscriptionDetails(userId, Instant.now());
        return active.isEmpty() ? null : active.get(0);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getMyPaymentHistory(int userId) {
        return paymentRepository.findHistoryByUserId(userId);
    }

    @Transactional
    public CancelSubscriptionResponse cancelSubscription(int userId, UUID subscriptionId) {
        UserSubscription subscription = subscriptionRepository
                .findByIdAndUserIdAndStatus(subscriptionId, userId, "active")
                .orElseThrow(() -> ApiException.notFound("No active subscription found to cancel."));
        subscription.setStatus("cancelled");
        subscription.setCancelledAt(Instant.now());
        UserSubscription saved = subscriptionRepository.save(subscription);
        return new CancelSubscriptionResponse("Subscription cancelled.", paymentMapper.toSubscriptionResponse(saved));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> adminGetAllPayments(String status, int limit, int offset) {
        int page = offset / Math.max(limit, 1);
        return paymentRepository.findAdminPayments(status, PageRequest.of(page, limit));
    }

    @Transactional(readOnly = true)
    public RevenueStatsResponse adminGetRevenueStats() {
        List<Payment> allPayments = paymentRepository.findAll();
        Instant startOfMonth = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1).atStartOfDay().toInstant(ZoneOffset.UTC);

        int totalPaid = 0;
        BigDecimal totalRevenue = BigDecimal.ZERO;
        int totalFailed = 0;
        int totalPending = 0;
        int monthOrders = 0;
        BigDecimal monthRevenue = BigDecimal.ZERO;

        for (Payment p : allPayments) {
            if ("paid".equals(p.getStatus())) {
                totalPaid++;
                if (p.getAmountInr() != null) {
                    totalRevenue = totalRevenue.add(p.getAmountInr());
                }
                if (p.getCreatedAt() != null && !p.getCreatedAt().isBefore(startOfMonth)) {
                    monthOrders++;
                    if (p.getAmountInr() != null) {
                        monthRevenue = monthRevenue.add(p.getAmountInr());
                    }
                }
            } else if ("failed".equals(p.getStatus())) {
                totalFailed++;
            } else if ("created".equals(p.getStatus())) {
                totalPending++;
            }
        }

        return new RevenueStatsResponse(totalPaid, totalRevenue, totalFailed, totalPending, monthOrders, monthRevenue);
    }
}
