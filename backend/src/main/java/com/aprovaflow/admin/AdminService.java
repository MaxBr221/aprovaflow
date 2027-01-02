package com.aprovaflow.admin;

import com.aprovaflow.ai.AiUsageLogRepository;
import com.aprovaflow.billing.Subscription;
import com.aprovaflow.billing.SubscriptionRepository;
import com.aprovaflow.billing.SubscriptionStatus;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ForbiddenException;
import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.common.exception.UnauthorizedException;
import com.aprovaflow.support.SupportNotificationSender;
import com.aprovaflow.support.SupportTicket;
import com.aprovaflow.support.SupportTicketRepository;
import com.aprovaflow.support.SupportTicketResponse;
import com.aprovaflow.support.SupportTicketStatus;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {

    private static final Logger log = LoggerFactory.getLogger(AdminService.class);
    private static final int MAX_USER_SEARCH_RESULTS = 100;

    private final AdminProperties adminProperties;
    private final UserRepository userRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final SupportTicketRepository supportTicketRepository;
    private final AiUsageLogRepository aiUsageLogRepository;
    private final SupportNotificationSender notificationSender;
    private final Clock clock;

    public AdminService(
            AdminProperties adminProperties,
            UserRepository userRepository,
            SubscriptionRepository subscriptionRepository,
            SupportTicketRepository supportTicketRepository,
            AiUsageLogRepository aiUsageLogRepository,
            SupportNotificationSender notificationSender,
            Clock clock) {
        this.adminProperties = adminProperties;
        this.userRepository = userRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.supportTicketRepository = supportTicketRepository;
        this.aiUsageLogRepository = aiUsageLogRepository;
        this.notificationSender = notificationSender;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AdminOverviewResponse getOverview(UUID actorUserId) {
        requireAdmin(actorUserId);
        Instant now = clock.instant();

        Set<UUID> paidUserIds = collectActivePaidUserIds();
        List<User> users = userRepository.findAll();

        long paidPro = 0L;
        long courtesyPro = 0L;
        long free = 0L;
        for (User user : users) {
            if (paidUserIds.contains(user.getId())) {
                paidPro++;
            } else if (user.effectivePlanType(now) == PlanType.PRO) {
                courtesyPro++;
            } else {
                free++;
            }
        }

        String currentMonth = YearMonth.from(now.atZone(ZoneOffset.UTC)).toString();
        return new AdminOverviewResponse(
                users.size(),
                paidPro,
                courtesyPro,
                free,
                supportTicketRepository.countByStatus(SupportTicketStatus.OPEN),
                supportTicketRepository.countByStatus(SupportTicketStatus.IN_PROGRESS),
                supportTicketRepository.countByStatus(SupportTicketStatus.RESOLVED),
                aiUsageLogRepository.countCompletedInMonth(currentMonth));
    }

    @Transactional(readOnly = true)
    public List<SupportTicketResponse> listTickets(UUID actorUserId, SupportTicketStatus status) {
        requireAdmin(actorUserId);
        List<SupportTicket> tickets = status == null
                ? supportTicketRepository.findAllByOrderByCreatedAtDescIdDesc()
                : supportTicketRepository.findAllByStatusOrderByCreatedAtDescIdDesc(status);
        return tickets.stream().map(SupportTicketResponse::fromEntity).toList();
    }

    @Transactional
    public SupportTicketResponse replyToTicket(
            UUID actorUserId, UUID ticketId, AdminReplyTicketRequest request) {
        requireAdmin(actorUserId);
        if (request == null) {
            throw new BusinessRuleException("Informe a resposta para enviar ao usuário.");
        }
        SupportTicket ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Chamado de suporte não encontrado."));

        Instant now = clock.instant();
        SupportTicketStatus targetStatus = request.status() != null
                ? request.status()
                : SupportTicketStatus.RESOLVED;
        ticket.recordAdminReply(request.reply(), targetStatus, now);
        SupportTicket saved = supportTicketRepository.saveAndFlush(ticket);

        try {
            notificationSender.sendAdminReplyToRequester(saved);
        } catch (RuntimeException ex) {
            log.warn(
                    "Resposta do chamado {} salva, mas falhou ao acionar notificação por e-mail: {}",
                    saved.getId(),
                    ex.getMessage());
        }

        return SupportTicketResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public List<AdminUserResponse> listUsers(UUID actorUserId, String search) {
        requireAdmin(actorUserId);
        Instant now = clock.instant();
        String term = search == null ? "" : search.trim();
        Set<UUID> paidUserIds = collectActivePaidUserIds();

        return userRepository
                .searchForAdmin(term, PageRequest.of(0, MAX_USER_SEARCH_RESULTS))
                .stream()
                .map(u -> AdminUserResponse.from(u, now, paidUserIds.contains(u.getId())))
                .toList();
    }

    @Transactional
    public AdminUserResponse applyCourtesyAction(
            UUID actorUserId, UUID targetUserId, AdminCourtesyProRequest request) {
        requireAdmin(actorUserId);
        if (request == null || request.action() == null) {
            throw new BusinessRuleException("Escolha a ação de cortesia Pro.");
        }
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado."));

        boolean hasActivePaidSub = subscriptionRepository
                .findByUserId(targetUserId)
                .map(AdminService::isActivePaidSubscription)
                .orElse(false);
        if (hasActivePaidSub) {
            throw new BusinessRuleException(
                    "Este estudante possui uma assinatura paga ativa na Stripe.");
        }

        Instant now = clock.instant();
        switch (request.action()) {
            case DAYS_7 -> target.grantCourtesyPro(now.plus(Duration.ofDays(7)), now);
            case DAYS_30 -> target.grantCourtesyPro(now.plus(Duration.ofDays(30)), now);
            case LIFETIME -> target.grantCourtesyPro(null, now);
            case REVOKE_TO_FREE -> target.revokeCourtesyPro(now);
        }

        User saved = userRepository.saveAndFlush(target);
        return AdminUserResponse.from(saved, now, false);
    }

    private User requireAdmin(UUID actorUserId) {
        if (actorUserId == null) {
            throw new UnauthorizedException("Sessão inválida ou expirada.");
        }
        User actor = userRepository.findById(actorUserId)
                .orElseThrow(() -> new UnauthorizedException("Sessão inválida ou expirada."));
        if (!adminProperties.isAdminEmail(actor.getEmail())) {
            throw new ForbiddenException("Acesso restrito a administradores do AprovaFlow.");
        }
        return actor;
    }

    private Set<UUID> collectActivePaidUserIds() {
        Set<UUID> paidIds = new HashSet<>();
        for (Subscription sub : subscriptionRepository.findAll()) {
            if (isActivePaidSubscription(sub)) {
                paidIds.add(sub.getUserId());
            }
        }
        return paidIds;
    }

    private static boolean isActivePaidSubscription(Subscription sub) {
        if (sub == null || sub.getStatus() != SubscriptionStatus.ACTIVE) {
            return false;
        }
        boolean hasExternalSub = sub.getExternalSubscriptionId() != null
                && !sub.getExternalSubscriptionId().isBlank();
        boolean hasExternalCus = sub.getExternalCustomerId() != null
                && !sub.getExternalCustomerId().isBlank();
        return hasExternalSub || hasExternalCus;
    }
}
