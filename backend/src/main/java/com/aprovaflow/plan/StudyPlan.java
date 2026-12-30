package com.aprovaflow.plan;

import com.aprovaflow.common.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "study_plans")
public class StudyPlan {

    public static final int MAX_NAME_LENGTH = 150;
    public static final int MAX_DESCRIPTION_LENGTH = 500;

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "name", nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(name = "description", length = MAX_DESCRIPTION_LENGTH)
    private String description;

    @Column(name = "exam_date")
    private LocalDate examDate;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected StudyPlan() {
        // Exigido pelo JPA.
    }

    private StudyPlan(
            UUID id,
            UUID userId,
            String name,
            String description,
            LocalDate examDate,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id não pode ser nulo");
        this.userId = Objects.requireNonNull(userId, "userId não pode ser nulo");
        this.name = name;
        this.description = description;
        this.examDate = examDate;
        this.active = active;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static StudyPlan create(
            UUID userId,
            String rawName,
            String rawDescription,
            LocalDate examDate,
            boolean active,
            Instant now) {
        if (userId == null) {
            throw new BusinessRuleException("O estudante do edital é obrigatório.");
        }
        Instant timestamp = requireTimestamp(now);
        String normalizedName = normalizeName(rawName);
        String normalizedDescription = normalizeDescription(rawDescription);

        return new StudyPlan(
                UUID.randomUUID(),
                userId,
                normalizedName,
                normalizedDescription,
                examDate,
                active,
                timestamp,
                timestamp);
    }

    public void updateDetails(
            String rawName,
            String rawDescription,
            LocalDate newExamDate,
            Instant now) {
        Instant timestamp = requireTimestamp(now);
        String normalizedName = normalizeName(rawName);
        String normalizedDescription = normalizeDescription(rawDescription);

        this.name = normalizedName;
        this.description = normalizedDescription;
        this.examDate = newExamDate;
        this.updatedAt = timestamp;
    }

    public void activate(Instant now) {
        Instant timestamp = requireTimestamp(now);
        if (!this.active) {
            this.active = true;
            this.updatedAt = timestamp;
        }
    }

    public void deactivate(Instant now) {
        Instant timestamp = requireTimestamp(now);
        if (this.active) {
            this.active = false;
            this.updatedAt = timestamp;
        }
    }

    private static String normalizeName(String rawName) {
        if (rawName == null) {
            throw new BusinessRuleException("O nome do edital é obrigatório.");
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessRuleException("O nome do edital é obrigatório.");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new BusinessRuleException(
                    "O nome do edital deve ter no máximo " + MAX_NAME_LENGTH + " caracteres.");
        }
        return trimmed;
    }

    private static String normalizeDescription(String rawDescription) {
        if (rawDescription == null) {
            return null;
        }
        String trimmed = rawDescription.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new BusinessRuleException(
                    "A descrição do edital deve ter no máximo " + MAX_DESCRIPTION_LENGTH + " caracteres.");
        }
        return trimmed;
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

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public LocalDate getExamDate() {
        return examDate;
    }

    public boolean isActive() {
        return active;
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
        if (!(o instanceof StudyPlan other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : getClass().hashCode();
    }
}
