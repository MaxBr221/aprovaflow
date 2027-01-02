package com.aprovaflow.support;

import java.time.Instant;
import java.util.UUID;

public record SupportTicketResponse(
        UUID id,
        String requesterName,
        String requesterEmail,
        SupportTicketCategory category,
        String subject,
        String message,
        String pageUrl,
        SupportTicketStatus status,
        String adminReply,
        Instant repliedAt,
        Instant createdAt) {

    public static SupportTicketResponse fromEntity(SupportTicket ticket) {
        return new SupportTicketResponse(
                ticket.getId(),
                ticket.getRequesterName(),
                ticket.getRequesterEmail(),
                ticket.getCategory(),
                ticket.getSubject(),
                ticket.getMessage(),
                ticket.getPageUrl(),
                ticket.getStatus(),
                ticket.getAdminReply(),
                ticket.getRepliedAt(),
                ticket.getCreatedAt());
    }
}
