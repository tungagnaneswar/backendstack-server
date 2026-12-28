package com.example.backendstack.service.email;

import com.example.backendstack.config.AppProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Transactional email delivery using the Brevo v3 HTTP API.
 */
@Component
public class BrevoEmailSender implements EmailSender {

    private static final String BREVO_URL = "https://api.brevo.com/v3/smtp/email";

    private final RestClient restClient;
    private final AppProperties properties;

    public BrevoEmailSender(RestClient.Builder builder, AppProperties properties) {
        this.restClient = builder.build();
        this.properties = properties;
    }

    @Override
    public String provider() {
        return "brevo";
    }

    @Override
    public boolean isConfigured() {
        AppProperties.Email cfg = properties.email();
        return cfg != null
                && cfg.brevoApiKey() != null && !cfg.brevoApiKey().isBlank()
                && cfg.from() != null && !cfg.from().isBlank();
    }

    @Override
    public void send(EmailMessage message) {
        AppProperties.Email cfg = properties.email();

        Map<String, Object> sender = new LinkedHashMap<>();
        sender.put("email", cfg.from().trim());
        if (cfg.fromName() != null && !cfg.fromName().isBlank()) {
            sender.put("name", cfg.fromName().trim());
        }

        Map<String, Object> recipient = new LinkedHashMap<>();
        recipient.put("email", message.toEmail());
        if (message.toName() != null && !message.toName().isBlank()) {
            recipient.put("name", message.toName().trim());
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sender", sender);
        payload.put("to", List.of(recipient));
        payload.put("subject", message.subject());
        payload.put("htmlContent", message.htmlBody());
        payload.put("textContent", message.textBody());

        restClient.post()
                .uri(BREVO_URL)
                .header("api-key", cfg.brevoApiKey().trim())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }
}
