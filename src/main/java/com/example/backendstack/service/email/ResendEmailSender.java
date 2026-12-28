package com.example.backendstack.service.email;

import com.example.backendstack.config.AppProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Transactional email delivery using the Resend HTTP API.
 */
@Component
public class ResendEmailSender implements EmailSender {

    private static final String RESEND_URL = "https://api.resend.com/emails";

    private final RestClient restClient;
    private final AppProperties properties;

    public ResendEmailSender(RestClient.Builder builder, AppProperties properties) {
        this.restClient = builder.build();
        this.properties = properties;
    }

    @Override
    public String provider() {
        return "resend";
    }

    @Override
    public boolean isConfigured() {
        AppProperties.Email cfg = properties.email();
        return cfg != null
                && cfg.resendApiKey() != null && !cfg.resendApiKey().isBlank()
                && cfg.from() != null && !cfg.from().isBlank();
    }

    @Override
    public void send(EmailMessage message) {
        AppProperties.Email cfg = properties.email();
        String fromHeader = (cfg.fromName() != null && !cfg.fromName().isBlank())
                ? cfg.fromName().trim() + " <" + cfg.from().trim() + ">"
                : cfg.from().trim();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("from", fromHeader);
        payload.put("to", List.of(message.toEmail()));
        payload.put("subject", message.subject());
        payload.put("html", message.htmlBody());
        payload.put("text", message.textBody());

        restClient.post()
                .uri(RESEND_URL)
                .header("Authorization", "Bearer " + cfg.resendApiKey().trim())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }
}
