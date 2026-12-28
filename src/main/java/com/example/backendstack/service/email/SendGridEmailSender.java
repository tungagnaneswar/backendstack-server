package com.example.backendstack.service.email;

import com.example.backendstack.config.AppProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Transactional email delivery using the SendGrid v3 Mail Send API.
 */
@Component
public class SendGridEmailSender implements EmailSender {

    private static final String SENDGRID_URL = "https://api.sendgrid.com/v3/mail/send";

    private final RestClient restClient;
    private final AppProperties properties;

    public SendGridEmailSender(RestClient.Builder builder, AppProperties properties) {
        this.restClient = builder.build();
        this.properties = properties;
    }

    @Override
    public String provider() {
        return "sendgrid";
    }

    @Override
    public boolean isConfigured() {
        AppProperties.Email cfg = properties.email();
        return cfg != null
                && cfg.sendgridApiKey() != null && !cfg.sendgridApiKey().isBlank()
                && cfg.from() != null && !cfg.from().isBlank();
    }

    @Override
    public void send(EmailMessage message) {
        AppProperties.Email cfg = properties.email();

        Map<String, Object> from = new LinkedHashMap<>();
        from.put("email", cfg.from().trim());
        if (cfg.fromName() != null && !cfg.fromName().isBlank()) {
            from.put("name", cfg.fromName().trim());
        }

        Map<String, Object> recipient = new LinkedHashMap<>();
        recipient.put("email", message.toEmail());
        if (message.toName() != null && !message.toName().isBlank()) {
            recipient.put("name", message.toName().trim());
        }

        Map<String, Object> payload = Map.of(
                "personalizations", List.of(Map.of("to", List.of(recipient))),
                "from", from,
                "subject", message.subject(),
                "content", List.of(
                        Map.of("type", "text/plain", "value", message.textBody()),
                        Map.of("type", "text/html", "value", message.htmlBody())
                )
        );

        restClient.post()
                .uri(SENDGRID_URL)
                .header("Authorization", "Bearer " + cfg.sendgridApiKey().trim())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }
}
