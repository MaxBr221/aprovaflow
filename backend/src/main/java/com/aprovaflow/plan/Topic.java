package com.aprovaflow.plan;

import com.aprovaflow.common.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.net.URI;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "topics")
public class Topic {

    public static final int MAX_NAME_LENGTH = 300;
    public static final int MAX_EXTERNAL_URL_LENGTH = 1000;

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "subject_id", nullable = false, updatable = false)
    private UUID subjectId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "name", nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(name = "external_questions_url", length = MAX_EXTERNAL_URL_LENGTH)
    private String externalQuestionsUrl;

    @Column(name = "is_completed", nullable = false)
    private boolean completed;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Topic() {
        // Exigido pelo JPA.
    }

    private Topic(
            UUID id,
            UUID subjectId,
            UUID userId,
            String name,
            String externalQuestionsUrl,
            boolean completed,
            int sortOrder,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id não pode ser nulo");
        this.subjectId = Objects.requireNonNull(subjectId, "subjectId não pode ser nulo");
        this.userId = Objects.requireNonNull(userId, "userId não pode ser nulo");
        this.name = name;
        this.externalQuestionsUrl = externalQuestionsUrl;
        this.completed = completed;
        this.sortOrder = sortOrder;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Topic create(
            UUID subjectId,
            UUID userId,
            String rawName,
            String rawExternalQuestionsUrl,
            int sortOrder,
            Instant now) {
        if (subjectId == null || userId == null) {
            throw new BusinessRuleException("A matéria e o estudante do tópico são obrigatórios.");
        }
        Instant timestamp = requireTimestamp(now);
        String normalizedName = normalizeName(rawName);
        String normalizedUrl = normalizeExternalQuestionsUrl(rawExternalQuestionsUrl);
        int validatedOrder = validateSortOrder(sortOrder);

        return new Topic(
                UUID.randomUUID(),
                subjectId,
                userId,
                normalizedName,
                normalizedUrl,
                false,
                validatedOrder,
                timestamp,
                timestamp);
    }

    public void updateDetails(String rawName, String rawExternalQuestionsUrl, Instant now) {
        Instant timestamp = requireTimestamp(now);
        String normalizedName = normalizeName(rawName);
        String normalizedUrl = normalizeExternalQuestionsUrl(rawExternalQuestionsUrl);

        this.name = normalizedName;
        this.externalQuestionsUrl = normalizedUrl;
        this.updatedAt = timestamp;
    }

    public boolean toggleCompleted(Instant now) {
        Instant timestamp = requireTimestamp(now);
        this.completed = !this.completed;
        this.updatedAt = timestamp;
        return this.completed;
    }

    public void updateSortOrder(int newSortOrder, Instant now) {
        Instant timestamp = requireTimestamp(now);
        this.sortOrder = validateSortOrder(newSortOrder);
        this.updatedAt = timestamp;
    }

    private static String normalizeName(String rawName) {
        if (rawName == null) {
            throw new BusinessRuleException("O nome do tópico é obrigatório.");
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessRuleException("O nome do tópico é obrigatório.");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new BusinessRuleException(
                    "O nome do tópico deve ter no máximo " + MAX_NAME_LENGTH + " caracteres.");
        }
        return trimmed;
    }

    private static String normalizeExternalQuestionsUrl(String rawUrl) {
        if (rawUrl == null) {
            return null;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_EXTERNAL_URL_LENGTH) {
            throw new BusinessRuleException(
                    "O link do caderno de questões deve ter no máximo "
                            + MAX_EXTERNAL_URL_LENGTH
                            + " caracteres.");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch <= 0x1F || ch == 0x7F) {
                throw new BusinessRuleException("O link do caderno de questões é inválido.");
            }
        }
        final URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("O link do caderno de questões deve ser uma URL válida.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BusinessRuleException("O link do caderno de questões deve usar HTTP ou HTTPS.");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new BusinessRuleException("O link do caderno de questões deve informar um domínio válido.");
        }
        return trimmed;
    }

    private static int validateSortOrder(int sortOrder) {
        if (sortOrder < 0) {
            throw new BusinessRuleException("A ordem do tópico não pode ser negativa.");
        }
        return sortOrder;
    }

    private static Instant requireTimestamp(Instant now) {
        if (now == null) {
            throw new BusinessRuleException("Timestamp é obrigatório.");
        }
        return now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSubjectId() {
        return subjectId;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getExternalQuestionsUrl() {
        return externalQuestionsUrl;
    }

    public boolean isCompleted() {
        return completed;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Topic other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : getClass().hashCode();
    }
}
