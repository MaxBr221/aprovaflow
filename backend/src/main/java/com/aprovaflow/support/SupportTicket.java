package com.aprovaflow.support;

import com.aprovaflow.common.exception.BadRequestException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Entity
@Table(name = "support_tickets")
public class SupportTicket {

    private static final Pattern BASIC_EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "requester_name", nullable = false, length = 120)
    private String requesterName;

    @Column(name = "requester_email", nullable = false, length = 254)
    private String requesterEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 32)
    private SupportTicketCategory category;

    @Column(name = "subject", nullable = false, length = 160)
    private String subject;

    @Column(name = "message", nullable = false, length = 3000)
    private String message;

    @Column(name = "page_url", length = 500)
    private String pageUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private SupportTicketStatus status;

    @Column(name = "admin_reply", length = 3000)
    private String adminReply;

    @Column(name = "replied_at")
    private Instant repliedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SupportTicket() {
        // Exigido pelo JPA.
    }

    private SupportTicket(
            UUID id,
            UUID userId,
            String requesterName,
            String requesterEmail,
            SupportTicketCategory category,
            String subject,
            String message,
            String pageUrl,
            SupportTicketStatus status,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id);
        this.userId = userId;
        this.requesterName = requesterName;
        this.requesterEmail = requesterEmail;
        this.category = Objects.requireNonNull(category);
        this.subject = subject;
        this.message = message;
        this.pageUrl = pageUrl;
        this.status = Objects.requireNonNull(status);
        this.createdAt = Objects.requireNonNull(createdAt);
        this.updatedAt = Objects.requireNonNull(updatedAt);
    }

    public static SupportTicket open(
            UUID userId,
            String requesterName,
            String requesterEmail,
            SupportTicketCategory category,
            String subject,
            String message,
            String pageUrl,
            Instant now) {
        String normalizedName = normalizeRequiredText(
                requesterName, 120, "Informe seu nome para enviar a mensagem.");
        String normalizedEmail = normalizeRequiredEmail(requesterEmail);
        SupportTicketCategory safeCategory = category != null ? category : SupportTicketCategory.QUESTION;
        String normalizedSubject = normalizeRequiredText(
                subject, 160, "Informe um assunto para a solicitação.");
        String normalizedMessage = normalizeRequiredText(
                message, 3000, "Descreva sua dúvida ou solicitação.");
        String normalizedPageUrl = sanitizePageUrl(pageUrl);

        return new SupportTicket(
                UUID.randomUUID(),
                userId,
                normalizedName,
                normalizedEmail,
                safeCategory,
                normalizedSubject,
                normalizedMessage,
                normalizedPageUrl,
                SupportTicketStatus.OPEN,
                now,
                now);
    }

    private static String normalizeRequiredText(String raw, int maxLen, String emptyError) {
        if (raw == null || raw.isBlank()) {
            throw new BadRequestException(emptyError);
        }
        String trimmed = raw.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }

    private static String normalizeRequiredEmail(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BadRequestException("Informe um e-mail válido para retorno.");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || !BASIC_EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new BadRequestException("Informe um e-mail válido para retorno.");
        }
        return normalized;
    }

    private static String sanitizePageUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 500) {
            trimmed = trimmed.substring(0, 500);
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (trimmed.startsWith("/")
                || lower.startsWith("http://")
                || lower.startsWith("https://")) {
            return trimmed;
        }
        throw new BadRequestException("URL da página de origem inválida.");
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getRequesterName() {
        return requesterName;
    }

    public String getRequesterEmail() {
        return requesterEmail;
    }

    public SupportTicketCategory getCategory() {
        return category;
    }

    public String getSubject() {
        return subject;
    }

    public String getMessage() {
        return message;
    }

    public String getPageUrl() {
        return pageUrl;
    }

    public SupportTicketStatus getStatus() {
        return status;
    }

    public String getAdminReply() {
        return adminReply;
    }

    public Instant getRepliedAt() {
        return repliedAt;
    }

    public void recordAdminReply(String rawReply, SupportTicketStatus nextStatus, Instant now) {
        Instant timestamp = Objects.requireNonNull(now, "Timestamp é obrigatório.");
        this.adminReply = normalizeRequiredText(
                rawReply, 3000, "Informe a resposta para enviar ao usuário.");
        this.status = nextStatus != null ? nextStatus : SupportTicketStatus.RESOLVED;
        this.repliedAt = timestamp;
        this.updatedAt = timestamp;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
