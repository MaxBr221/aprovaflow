package com.aprovaflow.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BadRequestException;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class SupportTicketServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-01T21:00:00Z");
    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final SupportTicketRepository supportTicketRepository =
            mock(SupportTicketRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final SupportNotificationSender notificationSender =
            mock(SupportNotificationSender.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final SupportTicketService service = new SupportTicketService(
            supportTicketRepository,
            userRepository,
            notificationSender,
            clock);

    @Test
    void createsTicketForAuthenticatedUserUsingAccountIdentityAndListsScopedHistory() {
        User student = User.createLocal("Maria", "maria@example.com", BCRYPT_HASH, NOW.minusSeconds(60));
        when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));
        when(supportTicketRepository.saveAndFlush(any(SupportTicket.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        CreateSupportTicketRequest request = new CreateSupportTicketRequest(
                "",
                "spoofed@evil.com",
                SupportTicketCategory.BUG,
                "Cronômetro zerou ao mudar de aba",
                "Ao trocar para Revisões e voltar, o contador reiniciou.",
                "https://app.aprovaflow.com.br/foco");

        SupportTicketResponse response = service.createTicket(Optional.of(student.getId()), request);

        assertThat(response.id()).isNotNull();
        assertThat(response.requesterName()).isEqualTo("Maria");
        assertThat(response.requesterEmail()).isEqualTo("maria@example.com");
        assertThat(response.category()).isEqualTo(SupportTicketCategory.BUG);
        assertThat(response.status()).isEqualTo(SupportTicketStatus.OPEN);
        assertThat(response.pageUrl()).isEqualTo("https://app.aprovaflow.com.br/foco");
        verify(notificationSender).sendNewTicketAlert(any(SupportTicket.class));

        SupportTicket persisted = SupportTicket.open(
                student.getId(),
                "Maria",
                "maria@example.com",
                SupportTicketCategory.QUESTION,
                "Dúvida sobre folha semanal",
                "Como configuro dois dias fixos?",
                null,
                NOW);
        when(supportTicketRepository.findAllByUserIdOrderByCreatedAtDescIdDesc(student.getId()))
                .thenReturn(List.of(persisted));

        List<SupportTicketResponse> history = service.listMyTickets(student.getId());
        assertThat(history).hasSize(1);
        assertThat(history.getFirst().subject()).isEqualTo("Dúvida sobre folha semanal");
    }

    @Test
    void createsTicketForGuestVisitorStillPersistingEvenWhenNotificationFailsAndRejectsInvalidGuest() {
        when(supportTicketRepository.saveAndFlush(any(SupportTicket.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        doThrow(new IllegalStateException("SMTP fora do ar"))
                .when(notificationSender)
                .sendNewTicketAlert(any(SupportTicket.class));

        SupportTicketResponse saved = service.createTicket(
                Optional.empty(),
                new CreateSupportTicketRequest(
                        "João Visitante",
                        "joao@example.com",
                        SupportTicketCategory.QUESTION,
                        "O plano Pro inclui flashcards?",
                        "Quero saber se o Anki funciona com Lacuna.",
                        "/planos"));

        assertThat(saved.requesterName()).isEqualTo("João Visitante");
        assertThat(saved.requesterEmail()).isEqualTo("joao@example.com");
        assertThat(saved.status()).isEqualTo(SupportTicketStatus.OPEN);

        assertThatThrownBy(() -> service.createTicket(
                Optional.empty(),
                new CreateSupportTicketRequest(
                        "  ",
                        "email-invalido",
                        SupportTicketCategory.QUESTION,
                        "Assunto",
                        "Mensagem válida",
                        null)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void rejectsUnsafePageUrlSchemesWhileAcceptingRelativeAndHttpUrls() {
        when(supportTicketRepository.saveAndFlush(any(SupportTicket.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> service.createTicket(
                Optional.empty(),
                new CreateSupportTicketRequest(
                        "Visitante",
                        "visitante@example.com",
                        SupportTicketCategory.OTHER,
                        "Teste XSS",
                        "Conteúdo normal",
                        "javascript:alert(1)")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("URL");
    }
}
