package com.aprovaflow.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.auth.AuthMailProperties;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

@Tag("unit")
class SupportNotificationSenderTest {

    @Test
    void setsReplyToStudentEmailAndResolvesRecipient() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        AuthMailProperties mailProps = new AuthMailProperties(
                true,
                "contato@aprovaflow.com.br",
                "https://aprovaflow.com.br",
                "smtp.example.com",
                587,
                "user",
                "pass",
                true,
                true);
        SupportProperties supportProps = new SupportProperties("dono@aprovaflow.com.br");
        SmtpSupportNotificationSender sender =
                new SmtpSupportNotificationSender(mailSender, mailProps, supportProps);

        SupportTicket ticket = SupportTicket.open(
                null,
                "Carla",
                "carla@example.com",
                SupportTicketCategory.BILLING,
                "Dúvida sobre reembolso",
                "Como cancelo no mensal?",
                "/planos",
                Instant.parse("2027-01-01T21:15:00Z"));

        sender.sendNewTicketAlert(ticket);

        verify(mailSender).send(mimeMessage);
        assertThat(mimeMessage.getSubject()).contains("Planos e Assinatura").contains("reembolso");
        assertThat(((InternetAddress) mimeMessage.getReplyTo()[0]).getAddress())
                .isEqualTo("carla@example.com");
        assertThat(((InternetAddress) mimeMessage.getAllRecipients()[0]).getAddress())
                .isEqualTo("dono@aprovaflow.com.br");
    }

    @Test
    void skipsLocalFallbackAndSwallowsSmtpFailuresGracefully() {
        SupportProperties emptySupportProps = new SupportProperties("");
        assertThat(emptySupportProps.resolveRecipient("no-reply@aprovaflow.local")).isEmpty();
        assertThat(emptySupportProps.resolveRecipient("suporte@aprovaflow.com.br"))
                .isEqualTo("suporte@aprovaflow.com.br");

        JavaMailSender mailSender = mock(JavaMailSender.class);
        AuthMailProperties localMailProps = new AuthMailProperties(
                false,
                "no-reply@aprovaflow.local",
                "http://localhost:5173",
                "",
                587,
                "",
                "",
                true,
                true);
        SupportTicket ticket = SupportTicket.open(
                null,
                "Carla",
                "carla@example.com",
                SupportTicketCategory.QUESTION,
                "Oi",
                "Teste",
                null,
                Instant.parse("2027-01-01T21:15:00Z"));

        SmtpSupportNotificationSender skipSender =
                new SmtpSupportNotificationSender(mailSender, localMailProps, emptySupportProps);
        skipSender.sendNewTicketAlert(ticket);
        verify(mailSender, never()).send(any(MimeMessage.class));

        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        doThrow(new MailSendException("SMTP timeout")).when(mailSender).send(mimeMessage);
        SmtpSupportNotificationSender failingSender = new SmtpSupportNotificationSender(
                mailSender,
                localMailProps,
                new SupportProperties("dono@aprovaflow.com.br"));

        assertThatCode(() -> failingSender.sendNewTicketAlert(ticket)).doesNotThrowAnyException();
    }

    @Test
    void sendsAdminReplyEmailDirectlyToRequesterAndSwallowsSmtpErrors() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        AuthMailProperties mailProps = new AuthMailProperties(
                true,
                "aprovaflow.br@gmail.com",
                "https://aprovaflow.com.br",
                "smtp-relay.brevo.com",
                587,
                "user",
                "pass",
                true,
                true);
        SupportProperties supportProps = new SupportProperties("aprovaflow.br@gmail.com");
        SmtpSupportNotificationSender sender =
                new SmtpSupportNotificationSender(mailSender, mailProps, supportProps);

        Instant now = Instant.parse("2027-01-02T14:00:00Z");
        SupportTicket ticket = SupportTicket.open(
                null,
                "Pedro",
                "pedro@example.com",
                SupportTicketCategory.QUESTION,
                "Mesclar editais",
                "Funciona para PF + PRF?",
                "/planos",
                now.minusSeconds(60));
        ticket.recordAdminReply("Sim! No Pro você mescla quantos editais quiser.", SupportTicketStatus.RESOLVED, now);

        sender.sendAdminReplyToRequester(ticket);

        verify(mailSender).send(mimeMessage);
        assertThat(mimeMessage.getSubject()).isEqualTo("Re: [AprovaFlow Suporte] Mesclar editais");
        assertThat(((InternetAddress) mimeMessage.getAllRecipients()[0]).getAddress())
                .isEqualTo("pedro@example.com");
        assertThat(mimeMessage.getContent().toString())
                .contains("Sim! No Pro você mescla quantos editais quiser.");
    }
}
