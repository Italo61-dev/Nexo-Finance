package com.nexofinance.backend.domain.auth;

import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.ByteArrayOutputStream;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailServiceTest {

    private static final String FRONTEND = "https://nexo.exemplo.app";

    private JavaMailSender senderReturningRealMessage() {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        return sender;
    }

    @Test
    void shouldSendResetEmailWithSenderNameAndEnvironmentLink() throws Exception {
        JavaMailSender sender = senderReturningRealMessage();
        EmailService service = new EmailService(sender, "smtp.exemplo.com", FRONTEND, "nao-responda@exemplo.com", false);

        service.sendPasswordResetEmail("pessoa@exemplo.com", "abc-123");

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(captor.capture());
        MimeMessage message = captor.getValue();
        message.saveChanges();

        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertThat(from.getAddress()).isEqualTo("nao-responda@exemplo.com");
        assertThat(from.getPersonal()).isEqualTo(EmailService.SENDER_NAME);
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("pessoa@exemplo.com");
        assertThat(message.getSubject()).isEqualTo(EmailService.RESET_SUBJECT);

        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        message.writeTo(raw);
        String body = raw.toString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(body).contains("text/plain").contains("text/html");
        // Corpo em quoted-printable: o "=" do link aparece como "=3D".
        assertThat(body).contains(FRONTEND + "/reset-password?token=3Dabc-123");
    }

    @Test
    void shouldNotSendWhenSmtpHostIsBlank() {
        JavaMailSender sender = senderReturningRealMessage();
        EmailService service = new EmailService(sender, "", FRONTEND, "nao-responda@exemplo.com", true);

        service.sendPasswordResetEmail("pessoa@exemplo.com", "abc-123");

        verify(sender, never()).send(any(MimeMessage.class));
    }

    @Test
    void shouldNotFailTheRequestWhenSmtpFails() {
        JavaMailSender sender = senderReturningRealMessage();
        doThrow(new MailSendException("fora do ar")).when(sender).send(any(MimeMessage.class));
        EmailService service = new EmailService(sender, "smtp.exemplo.com", FRONTEND, "nao-responda@exemplo.com", false);

        assertThatCode(() -> service.sendPasswordResetEmail("pessoa@exemplo.com", "abc-123"))
                .doesNotThrowAnyException();
    }

    @Test
    void htmlShouldUseTheResetLinkInButtonAndFallback() {
        String html = EmailService.buildResetPasswordHtml(FRONTEND + "/reset-password?token=x");

        assertThat(html).contains("href=\"" + FRONTEND + "/reset-password?token=x\"");
        assertThat(html.split("reset-password\\?token=x", -1)).hasSize(4);
        assertThat(html).contains("#00A859");
    }
}
