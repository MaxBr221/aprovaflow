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
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "study_sessions")
public class StudySession {

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "topic_id", nullable = false, updatable = false)
    private UUID topicId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "study_type", nullable = false, updatable = false, length = 20)
    private StudyType studyType;

    @Column(name = "duration_seconds", nullable = false, updatable = false)
    private int durationSeconds;

    @Column(name = "questions_attempted", nullable = false, updatable = false)
    private int questionsAttempted;

    @Column(name = "questions_correct", nullable = false, updatable = false)
    private int questionsCorrect;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "finished_at", nullable = false, updatable = false)
    private Instant finishedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected StudySession() {
        // Exigido pelo JPA.
    }

    private StudySession(
            UUID id,
            UUID topicId,
            UUID userId,
            StudyType studyType,
            int durationSeconds,
            int questionsAttempted,
            int questionsCorrect,
            Instant startedAt,
            Instant finishedAt,
            Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id não pode ser nulo");
        this.topicId = Objects.requireNonNull(topicId, "topicId não pode ser nulo");
        this.userId = Objects.requireNonNull(userId, "userId não pode ser nulo");
        this.studyType = Objects.requireNonNull(studyType, "studyType não pode ser nulo");
        this.durationSeconds = durationSeconds;
        this.questionsAttempted = questionsAttempted;
        this.questionsCorrect = questionsCorrect;
        this.startedAt = Objects.requireNonNull(startedAt, "startedAt não pode ser nulo");
        this.finishedAt = Objects.requireNonNull(finishedAt, "finishedAt não pode ser nulo");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt não pode ser nulo");
    }

    public static StudySession record(
            UUID topicId,
            UUID userId,
            StudyType studyType,
            int durationSeconds,
            int questionsAttempted,
            int questionsCorrect,
            Instant startedAt,
            Instant finishedAt,
            Instant createdAt) {
        if (topicId == null || userId == null) {
            throw new BusinessRuleException("O tópico e o estudante da sessão são obrigatórios.");
        }
        if (studyType == null) {
            throw new BusinessRuleException("O tipo de estudo da sessão é obrigatório.");
        }
        if (durationSeconds <= 0) {
            throw new BusinessRuleException("A duração líquida da sessão deve ser maior que zero.");
        }
        if (questionsAttempted < 0) {
            throw new BusinessRuleException("A quantidade de questões resolvidas não pode ser negativa.");
        }
        if (questionsCorrect < 0 || questionsCorrect > questionsAttempted) {
            throw new BusinessRuleException(
                    "A quantidade de acertos deve estar entre 0 e o total de questões resolvidas.");
        }
        if (startedAt == null || finishedAt == null || createdAt == null) {
            throw new BusinessRuleException("Os timestamps da sessão de estudo são obrigatórios.");
        }
        if (finishedAt.isBefore(startedAt)) {
            throw new BusinessRuleException(
                    "O término da sessão não pode ser anterior ao horário de início.");
        }

        return new StudySession(
                UUID.randomUUID(),
                topicId,
                userId,
                studyType,
                durationSeconds,
                questionsAttempted,
                questionsCorrect,
                startedAt,
                finishedAt,
                createdAt);
    }

    public BigDecimal accuracyRate() {
        if (questionsAttempted == 0) {
            return null;
        }
        return BigDecimal.valueOf(questionsCorrect)
                .multiply(ONE_HUNDRED)
                .divide(BigDecimal.valueOf(questionsAttempted), 2, RoundingMode.HALF_UP);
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

    public StudyType getStudyType() {
        return studyType;
    }

    public int getDurationSeconds() {
        return durationSeconds;
    }

    public int getQuestionsAttempted() {
        return questionsAttempted;
    }

    public int getQuestionsCorrect() {
        return questionsCorrect;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof StudySession other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : getClass().hashCode();
    }
}
