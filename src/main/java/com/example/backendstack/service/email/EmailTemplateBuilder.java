package com.example.backendstack.service.email;

import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Renders HTML-escaped transactional email templates for signup verification and password resets.
 */
@Component
public class EmailTemplateBuilder {

    public EmailMessage buildSignupVerification(
            String toEmail,
            String recipientName,
            String verifyUrl,
            int ttlMinutes
    ) {
        String safeName = friendlyName(recipientName);
        String expiryLabel = ttlMinutes >= 60 ? (ttlMinutes / 60) + " hours" : ttlMinutes + " minutes";
        String subject = "Verify your BackendStack email";

        String html = buildActionLayout(
                "Verify your email address",
                "Hi " + safeName + ",",
                "Welcome to BackendStack. Confirm your email address below to activate your account and begin your guided Java & system design onboarding.",
                "Verify Email Address",
                verifyUrl,
                "This single-use link expires in " + expiryLabel + ". If you did not create a BackendStack account, you can safely ignore this email."
        );

        String text = "Hi " + safeName + ",\n\n"
                + "Welcome to BackendStack. Verify your email address using the single-use link below (expires in " + expiryLabel + "):\n\n"
                + verifyUrl + "\n\n"
                + "If you did not create a BackendStack account, you can ignore this email.\n";

        return new EmailMessage(toEmail, safeName, subject, html, text);
    }

    public EmailMessage buildPasswordReset(
            String toEmail,
            String recipientName,
            String resetUrl,
            int ttlMinutes
    ) {
        String safeName = friendlyName(recipientName);
        String expiryLabel = ttlMinutes + " minutes";
        String subject = "Reset your BackendStack password";

        String html = buildActionLayout(
                "Reset your password",
                "Hi " + safeName + ",",
                "We received a request to reset the password for your BackendStack account. Click the button below to choose a new password.",
                "Reset Password",
                resetUrl,
                "This single-use link expires in " + expiryLabel + " and revokes active sessions once used. If you did not request a reset, ignore this email."
        );

        String text = "Hi " + safeName + ",\n\n"
                + "Reset your BackendStack password using the single-use link below (expires in " + expiryLabel + "):\n\n"
                + resetUrl + "\n\n"
                + "If you did not request a password reset, you can safely ignore this email.\n";

        return new EmailMessage(toEmail, safeName, subject, html, text);
    }

    private static String friendlyName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Engineer";
        }
        return raw.trim();
    }

    private static String buildActionLayout(
            String headline,
            String greeting,
            String intro,
            String ctaLabel,
            String actionUrl,
            String securityNote
    ) {
        String escapedHeadline = HtmlUtils.htmlEscape(headline);
        String escapedGreeting = HtmlUtils.htmlEscape(greeting);
        String escapedIntro = HtmlUtils.htmlEscape(intro);
        String escapedCta = HtmlUtils.htmlEscape(ctaLabel);
        String escapedUrl = HtmlUtils.htmlEscape(actionUrl);
        String escapedNote = HtmlUtils.htmlEscape(securityNote);

        return """
                <!DOCTYPE html>
                <html lang="en">
                <body style="margin:0;padding:24px;background-color:#f4f6f8;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#111827;">
                  <div style="max-width:540px;margin:0 auto;background:#ffffff;border:1px solid #e5e7eb;border-radius:16px;padding:32px;">
                    <div style="font-size:14px;font-weight:700;letter-spacing:0.04em;color:#0f766e;text-transform:uppercase;">BackendStack</div>
                    <h1 style="margin:12px 0 8px;font-size:22px;line-height:1.3;color:#111827;">%s</h1>
                    <p style="margin:0 0 12px;font-size:15px;line-height:1.6;color:#374151;">%s</p>
                    <p style="margin:0 0 24px;font-size:15px;line-height:1.6;color:#374151;">%s</p>
                    <p style="margin:0 0 24px;">
                      <a href="%s" style="display:inline-block;padding:12px 24px;background-color:#0f766e;color:#ffffff;font-size:15px;font-weight:600;text-decoration:none;border-radius:10px;">%s</a>
                    </p>
                    <p style="margin:0 0 16px;font-size:12px;line-height:1.6;color:#6b7280;">%s</p>
                    <hr style="border:none;border-top:1px solid #e5e7eb;margin:20px 0;" />
                    <p style="margin:0;font-size:12px;line-height:1.5;color:#6b7280;word-break:break-all;">
                      If the button does not work, copy this link into your browser:<br/>
                      <span style="color:#0f766e;">%s</span>
                    </p>
                  </div>
                </body>
                </html>
                """.formatted(
                escapedHeadline,
                escapedGreeting,
                escapedIntro,
                escapedUrl,
                escapedCta,
                escapedNote,
                escapedUrl
        );
    }
}
