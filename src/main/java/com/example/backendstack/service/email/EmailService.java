package com.example.backendstack.service.email;

import com.example.backendstack.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Facade dispatching signup verification and password-reset emails via the configured provider.
 */
@Slf4j
@Service
public class EmailService {

    private final AppProperties properties;
    private final EmailTemplateBuilder templates;
    private final Map<String, EmailSender> sendersByProvider;
    private final ConsoleEmailSender consoleFallback;

    public EmailService(
            AppProperties properties,
            EmailTemplateBuilder templates,
            List<EmailSender> senders,
            ConsoleEmailSender consoleFallback
    ) {
        this.properties = properties;
        this.templates = templates;
        this.sendersByProvider = senders.stream()
                .collect(Collectors.toMap(
                        s -> s.provider().toLowerCase(Locale.ROOT),
                        Function.identity(),
                        (a, b) -> a
                ));
        this.consoleFallback = consoleFallback;
    }

    public void sendSignupVerification(String toEmail, String recipientName, String rawToken, int ttlMinutes) {
        String url = buildFrontendActionUrl("/verify-email", rawToken);
        EmailMessage msg = templates.buildSignupVerification(toEmail, recipientName, url, ttlMinutes);
        dispatch(msg);
    }

    public void sendPasswordReset(String toEmail, String recipientName, String rawToken, int ttlMinutes) {
        String url = buildFrontendActionUrl("/reset-password", rawToken);
        EmailMessage msg = templates.buildPasswordReset(toEmail, recipientName, url, ttlMinutes);
        dispatch(msg);
    }

    private void dispatch(EmailMessage message) {
        String configuredName = properties.email() != null && properties.email().provider() != null
                ? properties.email().provider().trim().toLowerCase(Locale.ROOT)
                : "console";

        EmailSender sender = sendersByProvider.getOrDefault(configuredName, consoleFallback);
        if (properties.isProduction() && sender == consoleFallback) {
            throw new IllegalStateException("A production email provider is required.");
        }
        if (!sender.isConfigured()) {
            if (properties.isProduction()) {
                throw new IllegalStateException("Email provider '" + configuredName + "' is not configured.");
            }
            log.warn("Email provider '{}' lacks API key/from address; falling back to console sender in non-production.", configuredName);
            consoleFallback.send(message);
            return;
        }

        sender.send(message);
        log.info("Dispatched transactional email '{}' via provider={}", message.subject(), sender.provider());
    }

    private String buildFrontendActionUrl(String routePath, String rawToken) {
        String base = properties.resolveFrontendBaseUrl();
        String encodedToken = URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        return base + routePath + "#token=" + encodedToken;
    }
}
