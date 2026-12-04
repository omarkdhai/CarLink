package com.carlink.notification.email;

import com.carlink.TestProperties;
import com.carlink.auth.email.PasswordResetEmailComposer;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmtpEmailSenderTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final SmtpEmailSender sender = new SmtpEmailSender(mailSender, TestProperties.minimal());

    private String sendAndRead(String html) throws Exception {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        sender.sendHtml("owner@example.com", "Subject", html, "plain text");
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sent.capture());
        MimeMessage message = sent.getValue();
        message.saveChanges();
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        message.writeTo(raw);
        return raw.toString(StandardCharsets.UTF_8);
    }

    @Test
    void embedsTheLogoSoMailAppsThatBlockWebImagesStillShowIt() throws Exception {
        String html = new PasswordResetEmailComposer().compose("Sami", "https://carlink.test/r?token=x", 60).html();

        String raw = sendAndRead(html);

        assertThat(raw)
                .contains("multipart/related")
                .contains("Content-ID: <" + EmailLayout.LOGO_CID + ">")
                .contains("Content-Type: image/png")
                .contains("plain text");
    }

    @Test
    void addsNoAttachmentToHtmlWithoutTheLogo() throws Exception {
        String raw = sendAndRead("<p>no logo here</p>");

        assertThat(raw).doesNotContain("image/png");
    }
}
