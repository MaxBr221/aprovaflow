package com.aprovaflow.support;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupportTicketService {

    private static final Logger log = LoggerFactory.getLogger(SupportTicketService.class);
    private static final String USER_NOT_FOUND = "Estudante não encontrado.";

    private final SupportTicketRepository supportTicketRepository;
    private final UserRepository userRepository;
    private final SupportNotificationSender notificationSender;
    private final Clock clock;

    public SupportTicketService(
            SupportTicketRepository supportTicketRepository,
            UserRepository userRepository,
            SupportNotificationSender notificationSender,
            Clock clock) {
        this.supportTicketRepository = supportTicketRepository;
        this.userRepository = userRepository;
        this.notificationSender = notificationSender;
        this.clock = clock;
    }

    @Transactional
    public SupportTicketResponse createTicket(
            Optional<UUID> authenticatedUserId,
            CreateSupportTicketRequest request) {
        Instant now = clock.instant();
        final UUID resolvedUserId;
        final String resolvedName;
        final String resolvedEmail;

        if (authenticatedUserId.isPresent()) {
            User student = UserOwnedResources.requireOwned(
                    userRepository.findById(authenticatedUserId.get()),
                    USER_NOT_FOUND);
            resolvedUserId = student.getId();
            resolvedName = hasText(request.requesterName())
                    ? request.requesterName().trim()
                    : student.getName();
            resolvedEmail = student.getEmail();
        } else {
            resolvedUserId = null;
            resolvedName = request.requesterName();
            resolvedEmail = request.requesterEmail();
        }

        SupportTicket ticket = SupportTicket.open(
                resolvedUserId,
                resolvedName,
                resolvedEmail,
                request.category(),
                request.subject(),
                request.message(),
                request.pageUrl(),
                now);

        SupportTicket saved = supportTicketRepository.saveAndFlush(ticket);
        try {
            notificationSender.sendNewTicketAlert(saved);
        } catch (RuntimeException ex) {
            log.warn(
                    "Chamado {} persistido, mas houve falha na notificação de suporte: {}",
                    saved.getId(),
                    ex.getMessage());
        }
        return SupportTicketResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public List<SupportTicketResponse> listMyTickets(UUID currentUserId) {
        UserOwnedResources.requireOwned(
                userRepository.findById(currentUserId),
                USER_NOT_FOUND);

        return supportTicketRepository.findAllByUserIdOrderByCreatedAtDescIdDesc(currentUserId)
                .stream()
                .map(SupportTicketResponse::fromEntity)
                .toList();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
