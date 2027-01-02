package com.aprovaflow.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.ai.AiUsageLogRepository;
import com.aprovaflow.billing.BillingGateway;
import com.aprovaflow.billing.Subscription;
import com.aprovaflow.billing.SubscriptionRepository;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ForbiddenException;
import com.aprovaflow.support.SupportNotificationSender;
import com.aprovaflow.support.SupportTicket;
import com.aprovaflow.support.SupportTicketCategory;
import com.aprovaflow.support.SupportTicketRepository;
import com.aprovaflow.support.SupportTicketResponse;
import com.aprovaflow.support.SupportTicketStatus;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class AdminServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-02T14:00:00Z");
    private static final String HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final SubscriptionRepository subscriptionRepository = mock(SubscriptionRepository.class);
    private final SupportTicketRepository supportTicketRepository =
            mock(SupportTicketRepository.class);
    private final AiUsageLogRepository aiUsageLogRepository = mock(AiUsageLogRepository.class);
    private final SupportNotificationSender notificationSender =
            mock(SupportNotificationSender.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final User adminUser =
            User.createLocal("Max", "aprovaflow.br@gmail.com", HASH, NOW.minusSeconds(300));
    private final User regularUser =
            User.createLocal("Ana", "ana@example.com", HASH, NOW.minusSeconds(300));

    private AdminService buildService(List<String> adminEmails) {
        return new AdminService(
                new AdminProperties(adminEmails),
                userRepository,
                subscriptionRepository,
                supportTicketRepository,
                aiUsageLogRepository,
                notificationSender,
                clock);
    }

    @Test
    void rejectsNonAdminUsersAndEmptyAdminAllowlistFailClosed() {
        when(userRepository.findById(adminUser.getId())).thenReturn(Optional.of(adminUser));
        when(userRepository.findById(regularUser.getId())).thenReturn(Optional.of(regularUser));

        AdminService emptyAllowlistService = buildService(List.of());
        assertThatThrownBy(() -> emptyAllowlistService.getOverview(adminUser.getId()))
                .isInstanceOf(ForbiddenException.class);

        AdminService configuredService = buildService(List.of("  APROVAFLOW.BR@GMAIL.COM "));
        assertThatThrownBy(() -> configuredService.getOverview(regularUser.getId()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void repliesToSupportTicketUpdatingStatusAndSendingEmailToRequester() {
        when(userRepository.findById(adminUser.getId())).thenReturn(Optional.of(adminUser));
        SupportTicket ticket = SupportTicket.open(
                null,
                "Visitante",
                "visitante@example.com",
                SupportTicketCategory.QUESTION,
                "Tem extensão Chrome?",
                "Funciona no QConcursos?",
                "/ajuda",
                NOW.minusSeconds(120));
        when(supportTicketRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));
        when(supportTicketRepository.saveAndFlush(any(SupportTicket.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        AdminService service = buildService(List.of("aprovaflow.br@gmail.com"));
        SupportTicketResponse updated = service.replyToTicket(
                adminUser.getId(),
                ticket.getId(),
                new AdminReplyTicketRequest(
                        "Sim! A extensão funciona tanto no Tec quanto no QConcursos.",
                        SupportTicketStatus.RESOLVED));

        assertThat(updated.status()).isEqualTo(SupportTicketStatus.RESOLVED);
        assertThat(updated.adminReply())
                .isEqualTo("Sim! A extensão funciona tanto no Tec quanto no QConcursos.");
        assertThat(updated.repliedAt()).isEqualTo(NOW);
        verify(notificationSender).sendAdminReplyToRequester(ticket);
    }

    @Test
    void grantsTimedAndLifetimeCourtesyProAutoExpiresAfterDeadlineAndProtectsPaidStripeSubscribers() {
        when(userRepository.findById(adminUser.getId())).thenReturn(Optional.of(adminUser));
        when(userRepository.findById(regularUser.getId())).thenReturn(Optional.of(regularUser));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(subscriptionRepository.findByUserId(regularUser.getId())).thenReturn(Optional.empty());

        AdminService service = buildService(List.of("aprovaflow.br@gmail.com"));

        // 1. Concede +7 dias de Pro cortesia
        AdminUserResponse sevenDays = service.applyCourtesyAction(
                adminUser.getId(),
                regularUser.getId(),
                new AdminCourtesyProRequest(CourtesyProAction.DAYS_7));
        assertThat(sevenDays.planType()).isEqualTo(PlanType.PRO);
        assertThat(sevenDays.proCourtesyExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(regularUser.effectivePlanType(NOW.plus(Duration.ofDays(6)))).isEqualTo(PlanType.PRO);
        // Após o prazo de 7 dias expira automaticamente para FREE
        assertThat(regularUser.effectivePlanType(NOW.plus(Duration.ofDays(8)))).isEqualTo(PlanType.FREE);

        // 2. Concede Vitalício -> limpa expiração mantendo PRO
        AdminUserResponse lifetime = service.applyCourtesyAction(
                adminUser.getId(),
                regularUser.getId(),
                new AdminCourtesyProRequest(CourtesyProAction.LIFETIME));
        assertThat(lifetime.planType()).isEqualTo(PlanType.PRO);
        assertThat(lifetime.proCourtesyExpiresAt()).isNull();
        assertThat(regularUser.effectivePlanType(NOW.plus(Duration.ofDays(3650)))).isEqualTo(PlanType.PRO);

        // 3. Revoga cortesia de volta para FREE
        AdminUserResponse revoked = service.applyCourtesyAction(
                adminUser.getId(),
                regularUser.getId(),
                new AdminCourtesyProRequest(CourtesyProAction.REVOKE_TO_FREE));
        assertThat(revoked.planType()).isEqualTo(PlanType.FREE);

        // 4. Protege assinante pago ativo na Stripe contra revogação acidental
        User paidStudent = User.createLocal("Pago", "pago@example.com", HASH, NOW.minusSeconds(300));
        paidStudent.updatePlanType(PlanType.PRO, NOW.minusSeconds(60));
        Subscription activeStripeSub = Subscription.activeFromWebhook(
                paidStudent.getId(),
                BillingGateway.STRIPE,
                "cus_paid",
                "sub_paid",
                "cs_paid",
                NOW.plus(Duration.ofDays(30)),
                NOW.minusSeconds(60));
        when(userRepository.findById(paidStudent.getId())).thenReturn(Optional.of(paidStudent));
        when(subscriptionRepository.findByUserId(paidStudent.getId()))
                .thenReturn(Optional.of(activeStripeSub));

        assertThatThrownBy(() -> service.applyCourtesyAction(
                adminUser.getId(),
                paidStudent.getId(),
                new AdminCourtesyProRequest(CourtesyProAction.REVOKE_TO_FREE)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Stripe");
    }

    @Test
    void computesSaasOverviewMetricsSeparatingPaidProCourtesyProFreeAndTickets() {
        when(userRepository.findById(adminUser.getId())).thenReturn(Optional.of(adminUser));

        User paidUser = User.createLocal("Pago", "pago@example.com", HASH, NOW);
        paidUser.updatePlanType(PlanType.PRO, NOW);
        Subscription paidSub = Subscription.activeFromWebhook(
                paidUser.getId(), BillingGateway.STRIPE, "cus_1", "sub_1", "cs_1", null, NOW);

        User courtesyUser = User.createLocal("Influencer", "inf@example.com", HASH, NOW);
        courtesyUser.grantCourtesyPro(NOW.plus(Duration.ofDays(30)), NOW);

        User expiredCourtesy = User.createLocal("Expirado", "exp@example.com", HASH, NOW);
        expiredCourtesy.grantCourtesyPro(NOW.minus(Duration.ofDays(1)), NOW.minus(Duration.ofDays(8)));

        when(userRepository.findAll()).thenReturn(
                List.of(adminUser, regularUser, paidUser, courtesyUser, expiredCourtesy));
        when(subscriptionRepository.findAll()).thenReturn(List.of(paidSub));
        when(supportTicketRepository.countByStatus(SupportTicketStatus.OPEN)).thenReturn(3L);
        when(supportTicketRepository.countByStatus(SupportTicketStatus.IN_PROGRESS)).thenReturn(1L);
        when(supportTicketRepository.countByStatus(SupportTicketStatus.RESOLVED)).thenReturn(9L);
        when(aiUsageLogRepository.countCompletedInMonth("2027-01")).thenReturn(42L);

        AdminService service = buildService(List.of("aprovaflow.br@gmail.com"));
        AdminOverviewResponse overview = service.getOverview(adminUser.getId());

        assertThat(overview.totalUsers()).isEqualTo(5L);
        assertThat(overview.paidProUsers()).isEqualTo(1L);
        assertThat(overview.courtesyProUsers()).isEqualTo(1L);
        assertThat(overview.freeUsers()).isEqualTo(3L);
        assertThat(overview.openTickets()).isEqualTo(3L);
        assertThat(overview.inProgressTickets()).isEqualTo(1L);
        assertThat(overview.resolvedTickets()).isEqualTo(9L);
        assertThat(overview.aiRequestsThisMonth()).isEqualTo(42L);
    }
}
