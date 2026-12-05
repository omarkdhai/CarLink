package com.carlink.auth.email;

import com.carlink.common.config.CarLinkProperties;
import com.carlink.notification.email.EmailLayout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import static com.carlink.notification.email.EmailLayout.esc;

/** "Confirm your email address", sent after sign-up. */
@Component
public class VerificationEmailComposer {
    public record EmailContent(String subject, String html, String text) {}

    private final String site;

    /** For tests and previews: links the logo to the public site. */
    public VerificationEmailComposer() {
        this.site = EmailLayout.DEFAULT_SITE;
    }

    @Autowired
    public VerificationEmailComposer(CarLinkProperties properties) {
        this.site = EmailLayout.site(properties.publicUrl());
    }

    public EmailContent compose(String firstName, String verificationUrl, long expiryMinutes) {
        String subject = "Confirm your email address";
        String preheader = "Confirm your email address to finish setting up your CarLink account.";
        String hello = firstName == null || firstName.isBlank() ? "Hello," : "Hello " + firstName.trim() + ",";

        String content = EmailLayout.section(
                EmailLayout.heading("Welcome to CarLink!")
                        + EmailLayout.paragraph(esc(hello) + " thanks for signing up. Please confirm your email "
                                + "address to finish setting up your account.")
                        + EmailLayout.button(verificationUrl, "Confirm my email address")
                        + EmailLayout.note("This link expires in " + expiry(expiryMinutes) + ". If you didn&#39;t "
                                + "create a CarLink account, you can safely ignore this email.")
                        + EmailLayout.linkFallback("Button not working? Copy this link into your browser:",
                                verificationUrl),
                "34px 36px 34px");

        String html = EmailLayout.page(new EmailLayout.Page(site, EmailLayout.Lang.EN, subject, preheader,
                "Welcome", content,
                "You received this email because a CarLink account was created with this address."));

        String text = hello + "\n\n"
                + "Please confirm your email address by opening this link:\n"
                + verificationUrl + "\n\n"
                + "This link expires in " + expiry(expiryMinutes) + ". "
                + "If you didn't create a CarLink account, ignore this email.\n\nCarLink";
        return new EmailContent(subject, html, text);
    }

    /** 60 -> "1 hour", 1440 -> "24 hours", 45 -> "45 minutes". */
    static String expiry(long minutes) {
        if (minutes > 0 && minutes % 60 == 0) {
            long hours = minutes / 60;
            return hours + (hours == 1 ? " hour" : " hours");
        }
        return minutes + " minutes";
    }
}
