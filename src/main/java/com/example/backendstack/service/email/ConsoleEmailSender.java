package com.example.backendstack.service.email;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Safe non-production email sender used during local tests or when no HTTP mail key is set.
 */
@Slf4j
@Component
public class ConsoleEmailSender implements EmailSender {

    @Override
    public String provider() {
        return "console";
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public void send(EmailMessage message) {
        log.info("[CONSOLE-EMAIL] to={} subject='{}' body={}",
                message.toEmail(), message.subject(), message.textBody().replace('\n', ' '));
    }
}
