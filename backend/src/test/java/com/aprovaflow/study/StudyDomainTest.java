package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class StudyDomainTest {

    private static final UUID TOPIC_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant STARTED_AT = Instant.parse("2026-12-28T14:00:00Z");
    private static final Instant FINISHED_AT = Instant.parse("2026-12-28T14:45:00Z");

    @Test
    void recordsStudySessionAndEnforcesDurationQuestionAndTimestampInvariants() {
        StudySession withQuestions = StudySession.record(
                TOPIC_ID,
                USER_ID,
                StudyType.QUESTIONS,
                2700,
                30,
                23,
                STARTED_AT,
                FINISHED_AT,
                FINISHED_AT);

        assertThat(withQuestions.getId()).isNotNull();
        assertThat(withQuestions.getTopicId()).isEqualTo(TOPIC_ID);
        assertThat(withQuestions.getUserId()).isEqualTo(USER_ID);
        assertThat(withQuestions.getStudyType()).isEqualTo(StudyType.QUESTIONS);
        assertThat(withQuestions.getDurationSeconds()).isEqualTo(2700);
        assertThat(withQuestions.getQuestionsAttempted()).isEqualTo(30);
        assertThat(withQuestions.getQuestionsCorrect()).isEqualTo(23);
        assertThat(withQuestions.accuracyRate()).isEqualByComparingTo("76.67");

        StudySession theoryOnly = StudySession.record(
                TOPIC_ID,
                USER_ID,
                StudyType.THEORY,
                1800,
                0,
                0,
                STARTED_AT,
                FINISHED_AT,
                FINISHED_AT);
        assertThat(theoryOnly.accuracyRate()).isNull();

        assertThatThrownBy(() -> StudySession.record(
                TOPIC_ID, USER_ID, StudyType.LAW, 0, 0, 0, STARTED_AT, FINISHED_AT, FINISHED_AT))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> StudySession.record(
                TOPIC_ID, USER_ID, StudyType.REVIEW, 600, -1, 0, STARTED_AT, FINISHED_AT, FINISHED_AT))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> StudySession.record(
                TOPIC_ID, USER_ID, StudyType.QUESTIONS, 600, 10, 11, STARTED_AT, FINISHED_AT, FINISHED_AT))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> StudySession.record(
                TOPIC_ID, USER_ID, StudyType.QUESTIONS, 600, 10, 5, FINISHED_AT, STARTED_AT, FINISHED_AT))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void createsAndReschedulesReviewScheduleEnforcingNullableAccuracyBounds() {
        ReviewSchedule initial = ReviewSchedule.create(
                TOPIC_ID,
                USER_ID,
                null,
                ReviewStatus.ATTENTION,
                FINISHED_AT,
                LocalDate.of(2027, 1, 4),
                FINISHED_AT);

        assertThat(initial.getId()).isNotNull();
        assertThat(initial.getAccuracyRate()).isNull();
        assertThat(initial.getStatus()).isEqualTo(ReviewStatus.ATTENTION);
        assertThat(initial.getNextReviewDate()).isEqualTo(LocalDate.of(2027, 1, 4));

        Instant later = FINISHED_AT.plusSeconds(7200);
        initial.reschedule(
                new BigDecimal("85.5"),
                ReviewStatus.MASTERED,
                later,
                LocalDate.of(2027, 1, 27),
                later);

        assertThat(initial.getAccuracyRate()).isEqualByComparingTo("85.50");
        assertThat(initial.getStatus()).isEqualTo(ReviewStatus.MASTERED);
        assertThat(initial.getLastStudiedAt()).isEqualTo(later);
        assertThat(initial.getNextReviewDate()).isEqualTo(LocalDate.of(2027, 1, 27));
        assertThat(initial.getUpdatedAt()).isEqualTo(later);

        assertThatThrownBy(() -> ReviewSchedule.create(
                TOPIC_ID,
                USER_ID,
                new BigDecimal("100.01"),
                ReviewStatus.MASTERED,
                FINISHED_AT,
                LocalDate.of(2027, 1, 27),
                FINISHED_AT))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> ReviewSchedule.create(
                TOPIC_ID,
                USER_ID,
                new BigDecimal("-0.01"),
                ReviewStatus.CRITICAL,
                FINISHED_AT,
                LocalDate.of(2026, 12, 30),
                FINISHED_AT))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> ReviewSchedule.create(
                TOPIC_ID,
                USER_ID,
                null,
                null,
                FINISHED_AT,
                LocalDate.of(2027, 1, 4),
                FINISHED_AT))
                .isInstanceOf(BusinessRuleException.class);
    }
}
