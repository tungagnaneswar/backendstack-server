package com.example.backendstack.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.example.backendstack.config.AppProperties;
import com.example.backendstack.exception.ApiException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * Lightweight HTTPS client for Razorpay Orders API using Basic Auth.
 */
@Service
public class RazorpayClientService {

    private static final String RAZORPAY_ORDERS_URL = "https://api.razorpay.com/v1/orders";

    private final RestClient restClient;
    private final AppProperties properties;

    public RazorpayClientService(RestClient.Builder builder, AppProperties properties) {
        this.restClient = builder.build();
        this.properties = properties;
    }

    public boolean isConfigured() {
        return properties.razorpay().isConfigured();
    }

    public JsonNode createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        if (!isConfigured()) {
            throw ApiException.serviceUnavailable("Payment gateway not configured.");
        }
        String rawCreds = properties.razorpay().keyId() + ":" + properties.razorpay().keySecret();
        String basicAuth = "Basic " + Base64.getEncoder().encodeToString(rawCreds.getBytes(StandardCharsets.UTF_8));

        return restClient.post()
                .uri(RAZORPAY_ORDERS_URL)
                .header("Authorization", basicAuth)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "amount", amountPaise,
                        "currency", "INR",
                        "receipt", receipt,
                        "notes", notes
                ))
                .retrieve()
                .body(JsonNode.class);
    }
}
