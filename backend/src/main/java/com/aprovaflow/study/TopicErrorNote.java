package com.aprovaflow.study;

import com.aprovaflow.common.HttpUrlNormalizer;
import com.aprovaflow.common.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Entity
@Table(name = "topic_error_notes")
public class TopicErrorNote {

    public static final int MAX_SUMMARY_LENGTH = 600;
    public static final int MAX_DETAILS_LENGTH = 2000;
    public static final int MAX_ANSWER_LENGTH = 500;
    public static final int MAX_QUESTION_URL_LENGTH = 1000;

    private static final Pattern CLOZE_MARKER_PATTERN = Pattern.compile("\\{\\{[^{}]+\\}\\}");

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "topic_id", nullable = false, updatable = false)
    private UUID topicId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "summary", nullable = false, length = MAX_SUMMARY_LENGTH)
    private String summary;

    @Column(name = "details", length = MAX_DETAILS_LENGTH)
    private String details;

    @Column(name = "question_url", length = MAX_QUESTION_URL_LENGTH)
    private String questionUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "card_type", nullable = false, length = 20)
    private FlashcardType cardType;

    @Column(name = "answer", length = MAX_ANSWER_LENGTH)
    private String answer;

    @Column(name = "ease_factor", nullable = false, precision = 4, scale = 2)
    private BigDecimal easeFactor;

    @Column(name = "interval_days", nullable = false)
    private int intervalDays;

    @Column(name = "repetitions", nullable = false)
    private int repetitions;

    @Column(name = "lapses", nullable = false)
    private int lapses;

    @Column(name = "next_review_date", nullable = false)
    private LocalDate nextReviewDate;

    @Column(name = "last_reviewed_at")
    private Instant lastReviewedAt;

    @Column(name = "is_resolved", nullable = false)
    private boolean resolved;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TopicErrorNote() {
        // Exigido pelo JPA.
    }

    private TopicErrorNote(
            UUID id,
            UUID topicId,
            UUID userId,
            String summary,
            String details,
            String questionUrl,
            FlashcardType cardType,
            String answer,
            BigDecimal easeFactor,
            int intervalDays,
            int repetitions,
            int lapses,
            LocalDate nextReviewDate,
            Instant lastReviewedAt,
            boolean resolved,
            Instant resolvedAt,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id não pode ser nulo");
        this.topicId = Objects.requireNonNull(topicId, "topicId não pode ser nulo");
        this.userId = Objects.requireNonNull(userId, "userId não pode ser nulo");
        this.summary = summary;
        this.details = details;
        this.questionUrl = questionUrl;
        this.cardType = cardType;
        this.answer = answer;
        this.easeFactor = easeFactor;
        this.intervalDays = intervalDays;
        this.repetitions = repetitions;
        this.lapses = lapses;
        this.nextReviewDate = nextReviewDate;
        this.lastReviewedAt = lastReviewedAt;
        this.resolved = resolved;
        this.resolvedAt = resolvedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static TopicErrorNote create(
            UUID topicId,
            UUID userId,
            String rawSummary,
            String rawDetails,
            String rawQuestionUrl,
            Instant now) {
        return create(
                topicId,
                userId,
                rawSummary,
                rawDetails,
                rawQuestionUrl,
                FlashcardType.BASIC,
                null,
                now);
    }

    public static TopicErrorNote create(
            UUID topicId,
            UUID userId,
            String rawSummary,
            String rawDetails,
            String rawQuestionUrl,
            FlashcardType rawCardType,
            String rawAnswer,
            Instant now) {
        if (topicId == null || userId == null) {
            throw new BusinessRuleException("O tópico e o estudante da anotação são obrigatórios.");
        }
        Instant timestamp = requireTimestamp(now);
        FlashcardType resolvedType = rawCardType == null ? FlashcardType.BASIC : rawCardType;
        String normalizedSummary = normalizeSummary(rawSummary, resolvedType);
        LocalDate todayUtc = LocalDate.ofInstant(timestamp, ZoneOffset.UTC);

        return new TopicErrorNote(
                UUID.randomUUID(),
                topicId,
                userId,
                normalizedSummary,
                normalizeDetails(rawDetails),
                HttpUrlNormalizer.normalizeOptionalHttpUrl(
                        rawQuestionUrl,
                        MAX_QUESTION_URL_LENGTH,
                        "O link da questão"),
                resolvedType,
                normalizeAnswer(rawAnswer),
                FlashcardSm2Scheduler.INITIAL_EASE_FACTOR,
                0,
                0,
                0,
                todayUtc,
                null,
                false,
                null,
                timestamp,
                timestamp);
    }

    public void update(String rawSummary, String rawDetails, String rawQuestionUrl, Instant now) {
        update(rawSummary, rawDetails, rawQuestionUrl, this.cardType, this.answer, now);
    }

    public void update(
            String rawSummary,
            String rawDetails,
            String rawQuestionUrl,
            FlashcardType rawCardType,
            String rawAnswer,
            Instant now) {
        FlashcardType resolvedType = rawCardType == null ? FlashcardType.BASIC : rawCardType;
        this.cardType = resolvedType;
        this.summary = normalizeSummary(rawSummary, resolvedType);
        this.details = normalizeDetails(rawDetails);
        this.answer = normalizeAnswer(rawAnswer);
        this.questionUrl = HttpUrlNormalizer.normalizeOptionalHttpUrl(
                rawQuestionUrl,
                MAX_QUESTION_URL_LENGTH,
                "O link da questão");
        this.updatedAt = requireTimestamp(now);
    }

    public void applySm2Review(FlashcardRating rating, Instant now) {
        if (rating == null) {
            throw new BusinessRuleException("A avaliação do flashcard é obrigatória.");
        }
        Instant timestamp = requireTimestamp(now);
        LocalDate todayUtc = LocalDate.ofInstant(timestamp, ZoneOffset.UTC);
        FlashcardSm2Scheduler.ScheduleResult result = FlashcardSm2Scheduler.schedule(
                this.easeFactor,
                this.intervalDays,
                this.repetitions,
                this.lapses,
                rating,
                todayUtc);

        this.easeFactor = result.easeFactor();
        this.intervalDays = result.intervalDays();
        this.repetitions = result.repetitions();
        this.lapses = result.lapses();
        this.nextReviewDate = result.nextReviewDate();
        this.lastReviewedAt = timestamp;
        if (rating == FlashcardRating.DONE) {
            this.resolved = true;
            this.resolvedAt = timestamp;
        } else {
            this.resolved = false;
            this.resolvedAt = null;
        }
        this.updatedAt = timestamp;
    }

    public void toggleResolved(Instant now) {
        Instant timestamp = requireTimestamp(now);
        this.resolved = !this.resolved;
        this.resolvedAt = this.resolved ? timestamp : null;
        if (!this.resolved) {
            this.nextReviewDate = LocalDate.ofInstant(timestamp, ZoneOffset.UTC);
        }
        this.updatedAt = timestamp;
    }

    public boolean isDueOn(LocalDate dateUtc) {
        return !this.resolved
                && (this.nextReviewDate == null || !this.nextReviewDate.isAfter(dateUtc));
    }

    private static String normalizeSummary(String rawSummary, FlashcardType cardType) {
        if (rawSummary == null || rawSummary.trim().isEmpty()) {
            throw new BusinessRuleException("A pergunta ou resumo do erro é obrigatório.");
        }
        String trimmed = rawSummary.trim();
        if (trimmed.length() > MAX_SUMMARY_LENGTH) {
            throw new BusinessRuleException(
                    "A frente do flashcard deve ter no máximo " + MAX_SUMMARY_LENGTH + " caracteres.");
        }
        if (cardType == FlashcardType.CLOZE && !CLOZE_MARKER_PATTERN.matcher(trimmed).find()) {
            throw new BusinessRuleException(
                    "Para flashcard com Lacuna, marque ao menos um trecho entre {{...}}.");
        }
        return trimmed;
    }

    private static String normalizeDetails(String rawDetails) {
        if (rawDetails == null) {
            return null;
        }
        String trimmed = rawDetails.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_DETAILS_LENGTH) {
            throw new BusinessRuleException(
                    "Os detalhes do erro devem ter no máximo " + MAX_DETAILS_LENGTH + " caracteres.");
        }
        return trimmed;
    }

    private static String normalizeAnswer(String rawAnswer) {
        if (rawAnswer == null) {
            return null;
        }
        String trimmed = rawAnswer.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_ANSWER_LENGTH) {
            throw new BusinessRuleException(
                    "O gabarito deve ter no máximo " + MAX_ANSWER_LENGTH + " caracteres.");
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

    public UUID getTopicId() {
        return topicId;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getSummary() {
        return summary;
    }

    public String getDetails() {
        return details;
    }

    public String getQuestionUrl() {
        return questionUrl;
    }

    public FlashcardType getCardType() {
        return cardType;
    }

    public String getAnswer() {
        return answer;
    }

    public BigDecimal getEaseFactor() {
        return easeFactor;
    }

    public int getIntervalDays() {
        return intervalDays;
    }

    public int getRepetitions() {
        return repetitions;
    }

    public int getLapses() {
        return lapses;
    }

    public LocalDate getNextReviewDate() {
        return nextReviewDate;
    }

    public Instant getLastReviewedAt() {
        return lastReviewedAt;
    }

    public boolean isResolved() {
        return resolved;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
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
        if (!(o instanceof TopicErrorNote other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : getClass().hashCode();
    }
}
