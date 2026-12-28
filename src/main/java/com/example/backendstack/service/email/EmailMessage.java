package com.example.backendstack.service.email;

/**
 * Immutable outbound email payload passed to an {@link EmailSender} implementation.
 */
public record EmailMessage(
        String toEmail,
        String toName,
        String subject,
        String htmlBody,
        String textBody
) {
}
