package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ReviewEngineServiceTest {

    private static final Instant STUDIED_AT = Instant.parse("2026-12-28T23:30:00Z");
    private static final LocalDate STUDIED_DATE_UTC = LocalDate.of(2026, 12, 28);

    private final ReviewScheduleRepository reviewScheduleRepository = mock(ReviewScheduleRepository.class);
    private final ReviewEngineService service = new ReviewEngineService(reviewScheduleRepository);

    @Test
    void classifiesAllAccuracyBoundariesAndComputesUtcReviewDates() {
        // < 60% -> CRITICAL (+2 dias)
        ReviewDecision zeroPercent = service.evaluate(10, 0, STUDIED_AT, null);
        assertThat(zeroPercent.status()).isEqualTo(ReviewStatus.CRITICAL);
        assertThat(zeroPercent.accuracyRate()).isEqualByComparingTo("0.00");
        assertThat(zeroPercent.nextReviewDate()).isEqualTo(STUDIED_DATE_UTC.plusDays(2));

        ReviewDecision upperCritical = service.evaluate(10_000, 5_999, STUDIED_AT, null);
        assertThat(upperCritical.status()).isEqualTo(ReviewStatus.CRITICAL);
        assertThat(upperCritical.accuracyRate()).isEqualByComparingTo("59.99");
        assertThat(upperCritical.nextReviewDate()).isEqualTo(STUDIED_DATE_UTC.plusDays(2));

        // 60% a 79.99% -> ATTENTION (+7 dias)
        ReviewDecision lowerAttention = service.evaluate(5, 3, STUDIED_AT, null);
        assertThat(lowerAttention.status()).isEqualTo(ReviewStatus.ATTENTION);
        assertThat(lowerAttention.accuracyRate()).isEqualByComparingTo("60.00");
        assertThat(lowerAttention.nextReviewDate()).isEqualTo(STUDIED_DATE_UTC.plusDays(7));

        ReviewDecision upperAttention = service.evaluate(10_000, 7_999, STUDIED_AT, null);
        assertThat(upperAttention.status()).isEqualTo(ReviewStatus.ATTENTION);
        assertThat(upperAttention.accuracyRate()).isEqualByComparingTo("79.99");
        assertThat(upperAttention.nextReviewDate()).isEqualTo(STUDIED_DATE_UTC.plusDays(7));

        // >= 80% -> MASTERED (+30 dias)
        ReviewDecision lowerMastered = service.evaluate(5, 4, STUDIED_AT, null);
        assertThat(lowerMastered.status()).isEqualTo(ReviewStatus.MASTERED);
        assertThat(lowerMastered.accuracyRate()).isEqualByComparingTo("80.00");
        assertThat(lowerMastered.nextReviewDate()).isEqualTo(STUDIED_DATE_UTC.plusDays(30));

        ReviewDecision fullMastered = service.evaluate(15, 15, STUDIED_AT, null);
        assertThat(fullMastered.status()).isEqualTo(ReviewStatus.MASTERED);
        assertThat(fullMastered.accuracyRate()).isEqualByComparingTo("100.00");
        assertThat(fullMastered.nextReviewDate()).isEqualTo(STUDIED_DATE_UTC.plusDays(30));
    }

    @Test
    void assignsAttentionSevenDaysForZeroQuestionSessionsAndRejectsInvalidCounts() {
        ReviewDecision firstWithoutQuestions = service.evaluate(0, 0, STUDIED_AT, null);
        assertThat(firstWithoutQuestions.status()).isEqualTo(ReviewStatus.ATTENTION);
        assertThat(firstWithoutQuestions.accuracyRate()).isNull();
        assertThat(firstWithoutQuestions.nextReviewDate()).isEqualTo(STUDIED_DATE_UTC.plusDays(7));

        ReviewDecision subsequentWithoutQuestions =
                service.evaluate(0, 0, STUDIED_AT, new BigDecimal("72.50"));
        assertThat(subsequentWithoutQuestions.status()).isEqualTo(ReviewStatus.ATTENTION);
        assertThat(subsequentWithoutQuestions.accuracyRate()).isEqualByComparingTo("72.50");
        assertThat(subsequentWithoutQuestions.nextReviewDate()).isEqualTo(STUDIED_DATE_UTC.plusDays(7));

        assertThatThrownBy(() -> service.evaluate(-1, 0, STUDIED_AT, null))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> service.evaluate(10, 11, STUDIED_AT, null))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> service.evaluate(10, 5, null, null))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void upsertsReviewScheduleCreatingOnFirstSessionAndReschedulingSubsequentSessions() {
        UUID topicId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Instant firstFinished = Instant.parse("2026-12-28T10:00:00Z");

        when(reviewScheduleRepository.findByTopicIdAndUserId(topicId, userId))
                .thenReturn(Optional.empty());
        when(reviewScheduleRepository.saveAndFlush(any(ReviewSchedule.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        StudySession criticalSession = StudySession.record(
                topicId,
                userId,
                StudyType.QUESTIONS,
                1800,
                10,
                5,
                firstFinished.minusSeconds(1800),
                firstFinished,
                firstFinished);

        ReviewSchedule created = service.applySession(criticalSession, firstFinished);

        assertThat(created.getTopicId()).isEqualTo(topicId);
        assertThat(created.getUserId()).isEqualTo(userId);
        assertThat(created.getStatus()).isEqualTo(ReviewStatus.CRITICAL);
        assertThat(created.getAccuracyRate()).isEqualByComparingTo("50.00");
        assertThat(created.getLastStudiedAt()).isEqualTo(firstFinished);
        assertThat(created.getNextReviewDate()).isEqualTo(LocalDate.of(2026, 12, 30));

        // Segunda sessão sem questões: mantém 50.00% anterior, muda status para ATTENTION e agenda +7 dias
        Instant secondFinished = Instant.parse("2026-12-29T15:00:00Z");
        when(reviewScheduleRepository.findByTopicIdAndUserId(topicId, userId))
                .thenReturn(Optional.of(created));

        StudySession theorySession = StudySession.record(
                topicId,
                userId,
                StudyType.THEORY,
                2400,
                0,
                0,
                secondFinished.minusSeconds(2400),
                secondFinished,
                secondFinished);

        ReviewSchedule rescheduledWithoutQuestions = service.applySession(theorySession, secondFinished);
        assertThat(rescheduledWithoutQuestions.getId()).isEqualTo(created.getId());
        assertThat(rescheduledWithoutQuestions.getStatus()).isEqualTo(ReviewStatus.ATTENTION);
        assertThat(rescheduledWithoutQuestions.getAccuracyRate()).isEqualByComparingTo("50.00");
        assertThat(rescheduledWithoutQuestions.getLastStudiedAt()).isEqualTo(secondFinished);
        assertThat(rescheduledWithoutQuestions.getNextReviewDate()).isEqualTo(LocalDate.of(2027, 1, 5));

        // Terceira sessão com 90%: promove para MASTERED (+30 dias)
        Instant thirdFinished = Instant.parse("2027-01-05T12:00:00Z");
        StudySession masteredSession = StudySession.record(
                topicId,
                userId,
                StudyType.REVIEW,
                1500,
                20,
                18,
                thirdFinished.minusSeconds(1500),
                thirdFinished,
                thirdFinished);

        ReviewSchedule mastered = service.applySession(masteredSession, thirdFinished);
        assertThat(mastered.getId()).isEqualTo(created.getId());
        assertThat(mastered.getStatus()).isEqualTo(ReviewStatus.MASTERED);
        assertThat(mastered.getAccuracyRate()).isEqualByComparingTo("90.00");
        assertThat(mastered.getNextReviewDate()).isEqualTo(LocalDate.of(2027, 2, 4));
    }
}
