package com.aprovaflow.study;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewEngineService {

    public static final int CRITICAL_INTERVAL_DAYS = 2;
    public static final int ATTENTION_INTERVAL_DAYS = 7;
    public static final int MASTERED_INTERVAL_DAYS = 30;

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal ATTENTION_MIN_ACCURACY = new BigDecimal("60.00");
    private static final BigDecimal MASTERED_MIN_ACCURACY = new BigDecimal("80.00");

    private final ReviewScheduleRepository reviewScheduleRepository;

    public ReviewEngineService(ReviewScheduleRepository reviewScheduleRepository) {
        this.reviewScheduleRepository = reviewScheduleRepository;
    }

    @Transactional
    public ReviewSchedule applySession(StudySession session, Instant now) {
        if (session == null || now == null) {
            throw new BusinessRuleException("A sessão de estudo e o timestamp são obrigatórios.");
        }

        Optional<ReviewSchedule> existing = reviewScheduleRepository
                .findByTopicIdAndUserId(session.getTopicId(), session.getUserId());
        BigDecimal previousAccuracy = existing.map(ReviewSchedule::getAccuracyRate).orElse(null);

        ReviewDecision decision = evaluate(
                session.getQuestionsAttempted(),
                session.getQuestionsCorrect(),
                session.getFinishedAt(),
                previousAccuracy);

        return upsertSchedule(
                existing,
                session.getTopicId(),
                session.getUserId(),
                decision,
                session.getFinishedAt(),
                now);
    }

    @Transactional
    public Optional<ReviewSchedule> recalculateTopicSchedule(
            UUID userId,
            UUID topicId,
            List<StudySession> chronologicalSessions,
            Instant now) {
        if (userId == null || topicId == null || now == null) {
            throw new BusinessRuleException("Os identificadores e o timestamp são obrigatórios.");
        }

        if (chronologicalSessions == null || chronologicalSessions.isEmpty()) {
            reviewScheduleRepository.deleteByTopicIdAndUserId(topicId, userId);
            return Optional.empty();
        }

        ReviewDecision decision = null;
        Instant lastStudiedAt = null;
        for (StudySession session : chronologicalSessions) {
            BigDecimal previousAccuracy = decision != null ? decision.accuracyRate() : null;
            decision = evaluate(
                    session.getQuestionsAttempted(),
                    session.getQuestionsCorrect(),
                    session.getFinishedAt(),
                    previousAccuracy);
            lastStudiedAt = session.getFinishedAt();
        }

        Optional<ReviewSchedule> existing = reviewScheduleRepository.findByTopicIdAndUserId(topicId, userId);
        return Optional.of(upsertSchedule(existing, topicId, userId, decision, lastStudiedAt, now));
    }

    private ReviewSchedule upsertSchedule(
            Optional<ReviewSchedule> existing,
            UUID topicId,
            UUID userId,
            ReviewDecision decision,
            Instant lastStudiedAt,
            Instant now) {
        ReviewSchedule schedule;
        if (existing.isPresent()) {
            schedule = existing.get();
            schedule.reschedule(
                    decision.accuracyRate(),
                    decision.status(),
                    lastStudiedAt,
                    decision.nextReviewDate(),
                    now);
        } else {
            schedule = ReviewSchedule.create(
                    topicId,
                    userId,
                    decision.accuracyRate(),
                    decision.status(),
                    lastStudiedAt,
                    decision.nextReviewDate(),
                    now);
        }
        return reviewScheduleRepository.saveAndFlush(schedule);
    }

    public ReviewDecision evaluate(
            int questionsAttempted,
            int questionsCorrect,
            Instant studiedAt,
            BigDecimal previousAccuracyRate) {
        if (questionsAttempted < 0) {
            throw new BusinessRuleException("A quantidade de questões resolvidas não pode ser negativa.");
        }
        if (questionsCorrect < 0 || questionsCorrect > questionsAttempted) {
            throw new BusinessRuleException(
                    "A quantidade de acertos deve estar entre 0 e o total de questões resolvidas.");
        }
        if (studiedAt == null) {
            throw new BusinessRuleException("A data do estudo é obrigatória.");
        }

        LocalDate studyDateUtc = LocalDate.ofInstant(studiedAt, ZoneOffset.UTC);

        if (questionsAttempted == 0) {
            return new ReviewDecision(
                    ReviewStatus.ATTENTION,
                    previousAccuracyRate,
                    studyDateUtc.plusDays(ATTENTION_INTERVAL_DAYS));
        }

        BigDecimal accuracy = BigDecimal.valueOf(questionsCorrect)
                .multiply(ONE_HUNDRED)
                .divide(BigDecimal.valueOf(questionsAttempted), 2, RoundingMode.HALF_UP);

        if (accuracy.compareTo(ATTENTION_MIN_ACCURACY) < 0) {
            return new ReviewDecision(
                    ReviewStatus.CRITICAL,
                    accuracy,
                    studyDateUtc.plusDays(CRITICAL_INTERVAL_DAYS));
        }
        if (accuracy.compareTo(MASTERED_MIN_ACCURACY) < 0) {
            return new ReviewDecision(
                    ReviewStatus.ATTENTION,
                    accuracy,
                    studyDateUtc.plusDays(ATTENTION_INTERVAL_DAYS));
        }
        return new ReviewDecision(
                ReviewStatus.MASTERED,
                accuracy,
                studyDateUtc.plusDays(MASTERED_INTERVAL_DAYS));
    }
}
