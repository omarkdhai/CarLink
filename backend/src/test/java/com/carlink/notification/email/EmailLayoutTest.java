package com.carlink.notification.email;

import com.carlink.auth.email.PasswordResetEmailComposer;
import com.carlink.auth.email.VerificationEmailComposer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailLayoutTest {

    private static String page(String site) {
        return EmailLayout.page(new EmailLayout.Page(site, EmailLayout.Lang.EN, "Subject <x>", "Preview & more",
                "Label", EmailLayout.section(EmailLayout.heading("Hi")), "Why you got this"));
    }

    @Test
    void usesTheHostedPngLogoAndTheBrandFontNeverSvg() {
        String html = page("https://carlink.contact/");

        assertThat(html)
                .contains("<img src=\"https://carlink.contact/email/carlink-logo.png\"")
                .contains("alt=\"CarLink\"")
                .contains("Bricolage Grotesque")
                .contains("family=Bricolage+Grotesque")
                .doesNotContain("<svg")
                .doesNotContain("Segoe UI',Arial");
    }

    @Test
    void escapesTitleAndPreheaderAndFallsBackToThePublicSite() {
        String html = page(null);

        assertThat(html)
                .contains("<title>Subject &lt;x&gt;</title>")
                .contains("Preview &amp; more")
                .contains("https://carlink.contact/email/carlink-logo.png")
                .contains("mailto:" + EmailLayout.CONTACT_EMAIL)
                .doesNotContain("%s", "{{");
    }

    @Test
    void passwordResetIsBrandedWithAButtonAndALinkFallback() {
        var mail = new PasswordResetEmailComposer().compose("Sami <b>", "https://carlink.test/reset-password?token=abc", 60);

        assertThat(mail.subject()).isEqualTo("Reset your password");
        assertThat(mail.html())
                .contains("Hello Sami &lt;b&gt;,")
                .contains("href=\"https://carlink.test/reset-password?token=abc\"")
                .contains("Button not working?")
                .contains("expires in 60 minutes")
                .doesNotContain("<b>");
        assertThat(mail.text()).contains("https://carlink.test/reset-password?token=abc").contains("60 minutes");
    }

    @Test
    void verificationIsNowAnHtmlEmailInFrench() {
        var mail = new VerificationEmailComposer().compose("Amel", "https://carlink.test/verify-email?token=xyz", 1440);

        assertThat(mail.subject()).isEqualTo("Vérification de votre adresse email");
        assertThat(mail.html())
                .contains("<html lang=\"fr\"")
                .contains("Bonjour Amel,")
                .contains("Confirmer mon adresse email")
                .contains("href=\"https://carlink.test/verify-email?token=xyz\"")
                .contains("24 heures");
        assertThat(mail.text())
                .startsWith("Bonjour Amel,")
                .contains("https://carlink.test/verify-email?token=xyz");
    }
}
