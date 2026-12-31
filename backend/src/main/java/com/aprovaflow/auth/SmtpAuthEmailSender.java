package com.aprovaflow.auth;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

public class SmtpAuthEmailSender implements AuthEmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpAuthEmailSender.class);
    private static final DateTimeFormatter UTC_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private final JavaMailSender mailSender;
    private final AuthMailProperties properties;

    public SmtpAuthEmailSender(JavaMailSender mailSender, AuthMailProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    @Override
    public void sendVerificationEmail(AuthEmailMessage message) {
        String subject = "Confirme seu e-mail no AprovaFlow";
        String body = """
                Olá, %s!

                Confirme seu endereço de e-mail para proteger seu cadastro no AprovaFlow acessando o link abaixo:
                %s

                Este link expira em %s.
                Se você não realizou este cadastro, ignore este e-mail.
                """.formatted(
                safeName(message.recipientName()),
                message.actionUrl(),
                UTC_FORMATTER.format(message.expiresAt()));
        sendPlainText(message.recipientEmail(), subject, body);
    }

    @Override
    public void sendPasswordResetEmail(AuthEmailMessage message) {
        String subject = "Redefinição de senha no AprovaFlow";
        String body = """
                Olá, %s!

                Recebemos uma solicitação para redefinir sua senha no AprovaFlow.
                Acesse o link abaixo para criar uma nova senha:
                %s

                Este link expira em %s e pode ser usado apenas uma vez.
                Se você não solicitou a redefinição, ignore este e-mail.
                """.formatted(
                safeName(message.recipientName()),
                message.actionUrl(),
                UTC_FORMATTER.format(message.expiresAt()));
        sendPlainText(message.recipientEmail(), subject, body);
    }

    private void sendPlainText(String to, String subject, String body) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.from());
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(body, false);
            mailSender.send(message);
        } catch (MessagingException | MailException ex) {
            log.error("Falha ao enviar e-mail transacional '{}' via SMTP: {}", subject, ex.getMessage());
            throw new IllegalStateException("Não foi possível enviar o e-mail transacional.", ex);
        }
    }

    private static String safeName(String name) {
        return (name == null || name.isBlank()) ? "Estudante" : name.trim();
    }
}
