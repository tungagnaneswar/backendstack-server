package com.example.backendstack.service.email;

/**
 * Strategy contract for transactional email delivery providers (Brevo, Resend, SendGrid, Console).
 */
public interface EmailSender {

    String provider();

    boolean isConfigured();

    void send(EmailMessage message);
}
