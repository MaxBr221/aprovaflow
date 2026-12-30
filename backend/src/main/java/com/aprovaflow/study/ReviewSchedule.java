package com.aprovaflow.study;

import com.aprovaflow.common.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "review_schedules")
public class ReviewSchedule {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100).setScale(2, RoundingMode.UNNECESSARY);

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "topic_id", nullable = false, updatable = false, unique = true)
    private UUID topicId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "accuracy_rate", precision = 5, scale = 2)
    private BigDecimal accuracyRate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReviewStatus status;

    @Column(name = "last_studied_at", nullable = false)
    private Instant lastStudiedAt;

    @Column(name = "next_review_date", nullable = false)
    private LocalDate nextReviewDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ReviewSchedule() {
        // Exigido pelo JPA.
    }

    private ReviewSchedule(
            UUID id,
            UUID topicId,
            UUID userId,
            BigDecimal accuracyRate,
            ReviewStatus status,
            Instant lastStudiedAt,
            LocalDate nextReviewDate,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id não pode ser nulo");
        this.topicId = Objects.requireNonNull(topicId, "topicId não pode ser nulo");
        this.userId = Objects.requireNonNull(userId, "userId não pode ser nulo");
        this.accuracyRate = accuracyRate;
        this.status = Objects.requireNonNull(status, "status não pode ser nulo");
        this.lastStudiedAt = Objects.requireNonNull(lastStudiedAt, "lastStudiedAt não pode ser nulo");
        this.nextReviewDate = Objects.requireNonNull(nextReviewDate, "nextReviewDate não pode ser nulo");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt não pode ser nulo");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt não pode ser nulo");
    }

    public static ReviewSchedule create(
            UUID topicId,
            UUID userId,
            BigDecimal accuracyRate,
            ReviewStatus status,
            Instant lastStudiedAt,
            LocalDate nextReviewDate,
            Instant now) {
        if (topicId == null || userId == null) {
            throw new BusinessRuleException("O tópico e o estudante da revisão são obrigatórios.");
        }
        Instant timestamp = requireTimestamp(now);
        BigDecimal normalizedAccuracy = normalizeAccuracyRate(accuracyRate);
        ReviewStatus requiredStatus = requireStatus(status);
        Instant studiedAt = requireStudiedAt(lastStudiedAt);
        LocalDate reviewDate = requireReviewDate(nextReviewDate);

        return new ReviewSchedule(
                UUID.randomUUID(),
                topicId,
                userId,
                normalizedAccuracy,
                requiredStatus,
                studiedAt,
                reviewDate,
                timestamp,
                timestamp);
    }

    public void reschedule(
            BigDecimal accuracyRate,
            ReviewStatus status,
            Instant lastStudiedAt,
            LocalDate nextReviewDate,
            Instant now) {
        Instant timestamp = requireTimestamp(now);
        this.accuracyRate = normalizeAccuracyRate(accuracyRate);
        this.status = requireStatus(status);
        this.lastStudiedAt = requireStudiedAt(lastStudiedAt);
        this.nextReviewDate = requireReviewDate(nextReviewDate);
        this.updatedAt = timestamp;
    }

    private static BigDecimal normalizeAccuracyRate(BigDecimal accuracyRate) {
        if (accuracyRate == null) {
            return null;
        }
        BigDecimal scaled = accuracyRate.setScale(2, RoundingMode.HALF_UP);
        if (scaled.compareTo(ZERO) < 0 || scaled.compareTo(ONE_HUNDRED) > 0) {
            throw new BusinessRuleException("A taxa de acerto deve estar entre 0% e 100%.");
        }
        return scaled;
    }

    private static ReviewStatus requireStatus(ReviewStatus status) {
        if (status == null) {
            throw new BusinessRuleException("O status da revisão inteligente é obrigatório.");
        }
        return status;
    }

    private static Instant requireStudiedAt(Instant lastStudiedAt) {
        if (lastStudiedAt == null) {
            throw new BusinessRuleException("A data do último estudo é obrigatória.");
        }
        return lastStudiedAt;
    }

    private static LocalDate requireReviewDate(LocalDate nextReviewDate) {
        if (nextReviewDate == null) {
            throw new BusinessRuleException("A data da próxima revisão é obrigatória.");
        }
        return nextReviewDate;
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

    public UUID getTopicId() {
        return topicId;
    }

    public UUID getUserId() {
        return userId;
    }

    public BigDecimal getAccuracyRate() {
        return accuracyRate;
    }

    public ReviewStatus getStatus() {
        return status;
    }

    public Instant getLastStudiedAt() {
        return lastStudiedAt;
    }

    public LocalDate getNextReviewDate() {
        return nextReviewDate;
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
        if (!(o instanceof ReviewSchedule other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : getClass().hashCode();
    }
}
