package com.aprovaflow.support;

import com.aprovaflow.auth.AuthMailProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

public class SmtpSupportNotificationSender implements SupportNotificationSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpSupportNotificationSender.class);

    private final JavaMailSender mailSender;
    private final AuthMailProperties mailProperties;
    private final SupportProperties supportProperties;

    public SmtpSupportNotificationSender(
            JavaMailSender mailSender,
            AuthMailProperties mailProperties,
            SupportProperties supportProperties) {
        this.mailSender = mailSender;
        this.mailProperties = mailProperties;
        this.supportProperties = supportProperties;
    }

    @Override
    public void sendNewTicketAlert(SupportTicket ticket) {
        String recipient = supportProperties.resolveRecipient(mailProperties.from());
        if (recipient.isBlank()) {
            log.warn(
                    "Nenhum destinatário de suporte configurado (SUPPORT_TO_EMAIL). Chamado {} salvo apenas no banco.",
                    ticket.getId());
            return;
        }

        String subject = "[AprovaFlow Suporte - %s] %s".formatted(
                ticket.getCategory().label(),
                ticket.getSubject());
        String body = """
                Novo contato enviado pelo AprovaFlow

                Protocolo: %s
                Categoria: %s
                Usuário: %s <%s>
                User ID: %s
                Página de origem: %s

                Mensagem:
                %s
                """.formatted(
                ticket.getId(),
                ticket.getCategory().label(),
                ticket.getRequesterName(),
                ticket.getRequesterEmail(),
                ticket.getUserId() != null ? ticket.getUserId().toString() : "Visitante (não autenticado)",
                ticket.getPageUrl() != null ? ticket.getPageUrl() : "Não informada",
                ticket.getMessage());

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper =
                    new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(mailProperties.from());
            helper.setTo(recipient);
            helper.setReplyTo(ticket.getRequesterEmail());
            helper.setSubject(subject);
            helper.setText(body, false);
            mailSender.send(message);
        } catch (MessagingException | MailException ex) {
            log.warn(
                    "Chamado {} salvo no banco, mas falhou ao notificar suporte via SMTP: {}",
                    ticket.getId(),
                    ex.getMessage());
        }
    }

    @Override
    public void sendAdminReplyToRequester(SupportTicket ticket) {
        String senderFrom = mailProperties.from() == null ? "" : mailProperties.from().trim();
        if (senderFrom.isEmpty() || senderFrom.toLowerCase(java.util.Locale.ROOT).endsWith(".local")) {
            log.warn(
                    "Remetente SMTP não configurado para domínio externo (MAIL_FROM={}). Resposta do chamado {} salva apenas no banco.",
                    senderFrom,
                    ticket.getId());
            return;
        }
        if (ticket.getAdminReply() == null || ticket.getAdminReply().isBlank()) {
            return;
        }

        String subject = "Re: [AprovaFlow Suporte] " + ticket.getSubject();
        String body = """
                Olá, %s!

                Respondemos sua solicitação na Central de Ajuda do AprovaFlow:

                %s

                ---
                Protocolo: %s
                Assunto original: %s
                Sua mensagem:
                %s

                Atenciosamente,
                Equipe AprovaFlow
                """.formatted(
                ticket.getRequesterName(),
                ticket.getAdminReply(),
                ticket.getId(),
                ticket.getSubject(),
                ticket.getMessage());

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper =
                    new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(senderFrom);
            helper.setTo(ticket.getRequesterEmail());
            String replyTo = supportProperties.resolveRecipient(senderFrom);
            if (!replyTo.isBlank()) {
                helper.setReplyTo(replyTo);
            }
            helper.setSubject(subject);
            helper.setText(body, false);
            mailSender.send(message);
        } catch (MessagingException | MailException ex) {
            log.warn(
                    "Resposta do chamado {} salva no banco, mas falhou ao enviar e-mail para {}: {}",
                    ticket.getId(),
                    ticket.getRequesterEmail(),
                    ex.getMessage());
        }
    }
}
