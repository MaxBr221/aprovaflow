package com.aprovaflow.mockexam;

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
@Table(name = "mock_exams")
public class MockExam {

    public static final int MAX_TITLE_LENGTH = 150;
    public static final int MAX_NOTES_LENGTH = 500;
    public static final int MAX_TOTAL_QUESTIONS = 10_000;
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100.00");

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "title", nullable = false, length = MAX_TITLE_LENGTH)
    private String title;

    @Column(name = "taken_on", nullable = false)
    private LocalDate takenOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "scoring_mode", nullable = false, length = 20)
    private MockExamScoringMode scoringMode;

    @Column(name = "wrong_penalty", nullable = false, precision = 6, scale = 4)
    private BigDecimal wrongPenalty;

    @Column(name = "total_questions", nullable = false)
    private int totalQuestions;

    @Column(name = "correct_answers", nullable = false)
    private int correctAnswers;

    @Column(name = "wrong_answers", nullable = false)
    private int wrongAnswers;

    @Column(name = "blank_answers", nullable = false)
    private int blankAnswers;

    @Column(name = "raw_score", nullable = false, precision = 8, scale = 2)
    private BigDecimal rawScore;

    @Column(name = "net_score", nullable = false, precision = 8, scale = 2)
    private BigDecimal netScore;

    @Column(name = "net_percentage", nullable = false, precision = 6, scale = 2)
    private BigDecimal netPercentage;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Column(name = "notes", length = MAX_NOTES_LENGTH)
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MockExam() {
        // Exigido pelo JPA.
    }

    private MockExam(UUID id, UUID userId, Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id não pode ser nulo");
        this.userId = Objects.requireNonNull(userId, "userId não pode ser nulo");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt não pode ser nulo");
    }

    public record Spec(
            UUID planId,
            String title,
            LocalDate takenOn,
            MockExamScoringMode scoringMode,
            BigDecimal wrongPenalty,
            int totalQuestions,
            int correctAnswers,
            int wrongAnswers,
            int blankAnswers,
            Integer durationMinutes,
            String notes) {}

    public static MockExam record(UUID userId, Spec spec, Instant now) {
        if (userId == null) {
            throw new BusinessRuleException("O estudante do simulado é obrigatório.");
        }
        Instant timestamp = requireTimestamp(now);
        MockExam exam = new MockExam(UUID.randomUUID(), userId, timestamp);
        exam.applyState(spec, timestamp);
        return exam;
    }

    public void updateDetails(Spec spec, Instant now) {
        applyState(spec, requireTimestamp(now));
    }

    private void applyState(Spec spec, Instant timestamp) {
        if (spec == null) {
            throw new BusinessRuleException("Os dados do simulado são obrigatórios.");
        }
        if (spec.planId() == null) {
            throw new BusinessRuleException("O edital do simulado é obrigatório.");
        }
        if (spec.takenOn() == null) {
            throw new BusinessRuleException("A data de realização do simulado é obrigatória.");
        }
        if (spec.scoringMode() == null) {
            throw new BusinessRuleException("O critério de pontuação do simulado é obrigatório.");
        }

        String normalizedTitle = normalizeTitle(spec.title());
        String normalizedNotes = normalizeNotes(spec.notes());
        BigDecimal resolvedPenalty = spec.scoringMode().resolvePenalty(spec.wrongPenalty());
        validateCounts(
                spec.totalQuestions(),
                spec.correctAnswers(),
                spec.wrongAnswers(),
                spec.blankAnswers());

        if (spec.durationMinutes() != null && spec.durationMinutes() <= 0) {
            throw new BusinessRuleException("A duração do simulado deve ser maior que zero.");
        }

        BigDecimal computedRaw =
                BigDecimal.valueOf(spec.correctAnswers()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal deduction =
                resolvedPenalty.multiply(BigDecimal.valueOf(spec.wrongAnswers()));
        BigDecimal computedNet = BigDecimal.valueOf(spec.correctAnswers())
                .subtract(deduction)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal computedPercentage = computedNet
                .multiply(ONE_HUNDRED)
                .divide(BigDecimal.valueOf(spec.totalQuestions()), 2, RoundingMode.HALF_UP);

        this.planId = spec.planId();
        this.title = normalizedTitle;
        this.takenOn = spec.takenOn();
        this.scoringMode = spec.scoringMode();
        this.wrongPenalty = resolvedPenalty;
        this.totalQuestions = spec.totalQuestions();
        this.correctAnswers = spec.correctAnswers();
        this.wrongAnswers = spec.wrongAnswers();
        this.blankAnswers = spec.blankAnswers();
        this.rawScore = computedRaw;
        this.netScore = computedNet;
        this.netPercentage = computedPercentage;
        this.durationMinutes = spec.durationMinutes();
        this.notes = normalizedNotes;
        this.updatedAt = timestamp;
    }

    private static String normalizeTitle(String rawTitle) {
        if (rawTitle == null || rawTitle.trim().isEmpty()) {
            throw new BusinessRuleException("O título do simulado é obrigatório.");
        }
        String trimmed = rawTitle.trim();
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw new BusinessRuleException(
                    "O título do simulado deve ter no máximo " + MAX_TITLE_LENGTH + " caracteres.");
        }
        return trimmed;
    }

    private static String normalizeNotes(String rawNotes) {
        if (rawNotes == null) {
            return null;
        }
        String trimmed = rawNotes.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_NOTES_LENGTH) {
            throw new BusinessRuleException(
                    "As observações do simulado devem ter no máximo " + MAX_NOTES_LENGTH + " caracteres.");
        }
        return trimmed;
    }

    private static void validateCounts(
            int totalQuestions,
            int correctAnswers,
            int wrongAnswers,
            int blankAnswers) {
        if (totalQuestions <= 0 || totalQuestions > MAX_TOTAL_QUESTIONS) {
            throw new BusinessRuleException(
                    "O total de questões do simulado deve estar entre 1 e " + MAX_TOTAL_QUESTIONS + ".");
        }
        if (correctAnswers < 0 || wrongAnswers < 0 || blankAnswers < 0) {
            throw new BusinessRuleException(
                    "As quantidades de acertos, erros e questões em branco não podem ser negativas.");
        }
        long sum = (long) correctAnswers + wrongAnswers + blankAnswers;
        if (sum != totalQuestions) {
            throw new BusinessRuleException(
                    "A soma de acertos, erros e questões em branco deve ser igual ao total de questões.");
        }
    }

    private static Instant requireTimestamp(Instant now) {
        if (now == null) {
            throw new BusinessRuleException("O instante da operação é obrigatório.");
        }
        return now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getPlanId() {
        return planId;
    }

    public String getTitle() {
        return title;
    }

    public LocalDate getTakenOn() {
        return takenOn;
    }

    public MockExamScoringMode getScoringMode() {
        return scoringMode;
    }

    public BigDecimal getWrongPenalty() {
        return wrongPenalty;
    }

    public int getTotalQuestions() {
        return totalQuestions;
    }

    public int getCorrectAnswers() {
        return correctAnswers;
    }

    public int getWrongAnswers() {
        return wrongAnswers;
    }

    public int getBlankAnswers() {
        return blankAnswers;
    }

    public BigDecimal getRawScore() {
        return rawScore;
    }

    public BigDecimal getNetScore() {
        return netScore;
    }

    public BigDecimal getNetPercentage() {
        return netPercentage;
    }

    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public String getNotes() {
        return notes;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
