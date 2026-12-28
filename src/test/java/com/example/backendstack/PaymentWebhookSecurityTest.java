package com.example.backendstack;

import com.example.backendstack.entity.Payment;
import com.example.backendstack.util.CryptoUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {
        "app.razorpay.webhook-secret=test_webhook_secret_32_bytes_minimum_value"
})
class PaymentWebhookSecurityTest extends BaseApiIntegrationTest {

    private static final String SECRET = "test_webhook_secret_32_bytes_minimum_value";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void rejectsInvalidWebhookSignatureAndAcceptsValidRawBodySignature() throws Exception {
        String body = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_1\",\"order_id\":\"order_1\"}}}}";

        mockMvc.perform(post("/api/payments/webhook")
                        .header("x-razorpay-signature", "wrong")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post("/api/payments/webhook")
                        .header("x-razorpay-signature", "0".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setUserId(UUID.randomUUID());
        payment.setPlanId(UUID.randomUUID());
        payment.setRazorpayOrderId("order_1");
        payment.setStatus("paid");

        when(paymentRepository.findByRazorpayOrderId("order_1")).thenReturn(Optional.of(payment));

        String sig = CryptoUtil.hmacSha256Hex(SECRET, body.getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(post("/api/payments/webhook")
                        .header("x-razorpay-signature", sig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true))
                .andExpect(jsonPath("$.handled").value(true))
                .andExpect(jsonPath("$.event").value("payment.captured"));
    }
}
