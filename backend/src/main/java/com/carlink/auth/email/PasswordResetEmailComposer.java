package com.carlink.auth.email;

import com.carlink.common.config.CarLinkProperties;
import com.carlink.notification.email.EmailLayout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import static com.carlink.notification.email.EmailLayout.esc;

@Component
public class PasswordResetEmailComposer {
    public record EmailContent(String subject, String html, String text) {}

    private final String site;

    /** For tests and previews: links the logo to the public site. */
    public PasswordResetEmailComposer() {
        this.site = EmailLayout.DEFAULT_SITE;
    }

    @Autowired
    public PasswordResetEmailComposer(CarLinkProperties properties) {
        this.site = EmailLayout.site(properties.publicUrl());
    }

    public EmailContent compose(String firstName, String resetUrl, int expiryMinutes) {
        String subject = "Reset your password";
        String preheader = "Click the link to reset your password. Expires in " + expiryMinutes + " minutes.";
        String hello = firstName == null || firstName.isBlank() ? "Hello," : "Hello " + firstName.trim() + ",";

        String content = EmailLayout.section(
                EmailLayout.heading("Reset your password")
                        + EmailLayout.paragraph(esc(hello) + " we received a request to reset the password of "
                                + "your CarLink account. Click the button below to choose a new one.")
                        + EmailLayout.button(resetUrl, "Reset my password")
                        + EmailLayout.note("This link expires in " + expiryMinutes + " minutes and works only once. "
                                + "If you didn&#39;t request this reset, ignore this email: your password stays the same.")
                        + EmailLayout.linkFallback("Button not working? Copy this link into your browser:", resetUrl),
                "34px 36px 34px");

        String html = EmailLayout.page(new EmailLayout.Page(site, EmailLayout.Lang.EN, subject, preheader,
                "Account security", content,
                "You received this email because a password reset was requested for your CarLink account."));

        String text = hello + "\n\n"
                + "Click this link to reset your password:\n"
                + resetUrl + "\n\nThis link expires in " + expiryMinutes + " minutes.\n"
                + "If you didn't request this reset, ignore this email.\n\nCarLink";
        return new EmailContent(subject, html, text);
    }
}
