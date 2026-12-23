package com.nexofinance.backend.domain.auth;

import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;

/**
 * Envia o e-mail da recuperação de senha por SMTP (#138).
 * Sem SMTP configurado (MAIL_HOST vazio), só registra o link no log, como no ambiente local.
 * Em produção o link não vai para o log (app.mail.log-reset-link=false), porque ele dá acesso à conta.
 */
@Service
@Slf4j
public class EmailService {

    static final String SENDER_NAME = "Nexo Finance";
    static final String RESET_SUBJECT = "Redefinir sua senha - Nexo Finance";

    private final JavaMailSender mailSender;
    private final String mailHost;
    private final String frontendUrl;
    private final String fromEmail;
    private final boolean logResetLink;

    public EmailService(
            @Autowired(required = false) JavaMailSender mailSender,
            @Value("${spring.mail.host:}") String mailHost,
            @Value("${app.frontend.url:http://localhost:4200}") String frontendUrl,
            @Value("${app.mail.from:${spring.mail.username:}}") String fromEmail,
            @Value("${app.mail.log-reset-link:true}") boolean logResetLink) {
        this.mailSender = mailSender;
        this.mailHost = mailHost;
        this.frontendUrl = frontendUrl;
        this.fromEmail = fromEmail;
        this.logResetLink = logResetLink;
    }

    public void sendPasswordResetEmail(String toEmail, String token) {
        String resetLink = String.format("%s/reset-password?token=%s", frontendUrl, token);

        if (!isConfigured()) {
            if (logResetLink) {
                log.info("SMTP não configurado. Link de recuperação para {}: {}", toEmail, resetLink);
            } else {
                log.warn("SMTP não configurado: e-mail de recuperação não enviado para {}.", toEmail);
            }
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());

            helper.setFrom(fromEmail, SENDER_NAME);
            helper.setTo(toEmail);
            helper.setSubject(RESET_SUBJECT);
            helper.setText(buildResetPasswordText(resetLink), buildResetPasswordHtml(resetLink));

            mailSender.send(message);
            log.info("E-mail de recuperação de senha enviado para {}.", toEmail);
        } catch (Exception ex) {
            if (logResetLink) {
                log.warn("Falha ao enviar o e-mail via SMTP ({}). Link de recuperação para teste: {}",
                        ex.getMessage(), resetLink);
            } else {
                log.error("Falha ao enviar o e-mail de recuperação para {}: {}", toEmail, ex.getMessage());
            }
        }
    }

    private boolean isConfigured() {
        return mailSender != null && StringUtils.hasText(mailHost) && StringUtils.hasText(fromEmail);
    }

    static String buildResetPasswordText(String resetLink) {
        return """
            Nexo Finance

            Recebemos um pedido para redefinir a senha da sua conta.
            Para criar uma senha nova, abra o link abaixo:

            %s

            O link vale por 30 minutos.
            Se não foi você, ignore este e-mail: sua senha continua a mesma.
            """.formatted(resetLink);
    }

    static String buildResetPasswordHtml(String resetLink) {
        return """
            <!DOCTYPE html>
            <html lang="pt-BR">
            <body style="margin:0;padding:0;background:#F2F7F4;">
              <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#F2F7F4;padding:32px 16px;">
                <tr><td align="center">
                  <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:480px;background:#FFFFFF;border-radius:16px;font-family:Arial,Helvetica,sans-serif;color:#0F1F17;">
                    <tr><td style="padding:28px 28px 8px;font-size:20px;font-weight:bold;">
                      <span style="color:#00A859;">nexo</span> finance
                    </td></tr>
                    <tr><td style="padding:8px 28px 0;font-size:22px;font-weight:bold;">Redefinir sua senha</td></tr>
                    <tr><td style="padding:12px 28px 0;font-size:15px;line-height:22px;color:#3D5247;">
                      Recebemos um pedido para redefinir a senha da sua conta. Toque no botão para criar uma senha nova.
                    </td></tr>
                    <tr><td align="center" style="padding:28px;">
                      <a href="%1$s" style="display:inline-block;background:#00A859;color:#FFFFFF;padding:14px 28px;border-radius:999px;font-size:15px;font-weight:bold;text-decoration:none;">Criar senha nova</a>
                    </td></tr>
                    <tr><td style="padding:0 28px;font-size:13px;line-height:20px;color:#5C7066;">
                      O link vale por <strong>30 minutos</strong>. Se não foi você, ignore este e-mail: sua senha continua a mesma.
                    </td></tr>
                    <tr><td style="padding:16px 28px 28px;font-size:12px;line-height:18px;color:#7A8C83;">
                      Se o botão não abrir, copie este endereço no navegador:<br><a href="%1$s" style="color:#006B3C;word-break:break-all;">%1$s</a>
                    </td></tr>
                  </table>
                </td></tr>
              </table>
            </body>
            </html>
            """.formatted(resetLink);
    }
}
