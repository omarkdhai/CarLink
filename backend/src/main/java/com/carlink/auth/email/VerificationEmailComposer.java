package com.carlink.auth.email;

import com.carlink.common.config.CarLinkProperties;
import com.carlink.notification.email.EmailLayout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import static com.carlink.notification.email.EmailLayout.esc;

/** "Confirm your email address", sent after sign-up (French, like the original text). */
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
        String subject = "Vérification de votre adresse email";
        String preheader = "Confirmez votre adresse email pour activer votre compte CarLink.";
        String hello = firstName == null || firstName.isBlank() ? "Bonjour," : "Bonjour " + firstName.trim() + ",";

        String content = EmailLayout.section(
                EmailLayout.heading("Bienvenue sur CarLink !")
                        + EmailLayout.paragraph(esc(hello) + " merci pour votre inscription. Veuillez confirmer "
                                + "votre adresse email pour finaliser votre compte.")
                        + EmailLayout.button(verificationUrl, "Confirmer mon adresse email")
                        + EmailLayout.note("Ce lien expire dans " + expiry(expiryMinutes) + ". Si vous n&#39;avez "
                                + "pas créé de compte CarLink, ignorez simplement cet email.")
                        + EmailLayout.linkFallback("Le bouton ne fonctionne pas ? Copiez ce lien dans votre navigateur :",
                                verificationUrl),
                "34px 36px 34px");

        String html = EmailLayout.page(new EmailLayout.Page(site, EmailLayout.Lang.FR, subject, preheader,
                "Bienvenue", content,
                "Vous recevez cet email car un compte CarLink a été créé avec cette adresse."));

        String text = hello + "\n\n"
                + "Veuillez confirmer votre adresse email en cliquant sur ce lien :\n"
                + verificationUrl + "\n\n"
                + "Ce lien expire dans " + expiry(expiryMinutes) + ". "
                + "Si vous n'avez pas créé de compte CarLink, ignorez cet email.\n\nCarLink";
        return new EmailContent(subject, html, text);
    }

    /** 60 -> "1 heure", 1440 -> "24 heures", 45 -> "45 minutes". */
    static String expiry(long minutes) {
        if (minutes > 0 && minutes % 60 == 0) {
            long hours = minutes / 60;
            return hours + (hours == 1 ? " heure" : " heures");
        }
        return minutes + " minutes";
    }
}
