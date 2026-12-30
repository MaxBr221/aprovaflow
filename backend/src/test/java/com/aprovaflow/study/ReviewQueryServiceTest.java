package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BadRequestException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ReviewQueryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T15:00:00Z");
    private static final LocalDate TODAY_UTC = LocalDate.of(2026, 12, 28);
    private static final UUID USER_ID = UUID.randomUUID();

    private final ReviewScheduleRepository reviewScheduleRepository = mock(ReviewScheduleRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ReviewQueryService service = new ReviewQueryService(reviewScheduleRepository, clock);

    @Test
    void groupsReviewsByStatusComputesCountsAndAggregatesQuestions() {
        ReviewTopicRow overdueCritical = row(
                "Teoria do Crime",
                "Direito Penal",
                new BigDecimal("45.00"),
                ReviewStatus.CRITICAL,
                TODAY_UTC.minusDays(1),
                40L,
                18L);
        ReviewTopicRow todayAttention = row(
                "Atos Administrativos",
                "Direito Administrativo",
                new BigDecimal("70.00"),
                ReviewStatus.ATTENTION,
                TODAY_UTC,
                20L,
                14L);
        ReviewTopicRow futureMastered = row(
                "Crase",
                "Língua Portuguesa",
                new BigDecimal("92.00"),
                ReviewStatus.MASTERED,
                TODAY_UTC.plusDays(12),
                25L,
                23L);

        when(reviewScheduleRepository.findReviewRowsByUserId(USER_ID))
                .thenReturn(List.of(overdueCritical, todayAttention, futureMastered));

        ReviewsResponse all = service.list(USER_ID, null, false);

        assertThat(all.counts()).isEqualTo(new ReviewCountsResponse(1, 1, 1, 2));
        assertThat(all.items()).hasSize(3);
        assertThat(all.items().get(0).overdue()).isTrue();
        assertThat(all.items().get(0).dueToday()).isTrue();
        assertThat(all.items().get(0).totalQuestionsAttempted()).isEqualTo(40L);
        assertThat(all.items().get(0).totalQuestionsCorrect()).isEqualTo(18L);
        assertThat(all.items().get(1).overdue()).isFalse();
        assertThat(all.items().get(1).dueToday()).isTrue();
        assertThat(all.items().get(2).dueToday()).isFalse();

        assertThat(all.grouped().keySet()).containsExactly(
                ReviewStatus.CRITICAL, ReviewStatus.ATTENTION, ReviewStatus.MASTERED);
        assertThat(all.grouped().get(ReviewStatus.CRITICAL)).hasSize(1);
        assertThat(all.grouped().get(ReviewStatus.ATTENTION)).hasSize(1);
        assertThat(all.grouped().get(ReviewStatus.MASTERED)).hasSize(1);
    }

    @Test
    void filtersByDueTodayIncludingOverdueAndByStatusCaseInsensitively() {
        ReviewTopicRow overdueCritical = row(
                "Inquérito",
                "Processo Penal",
                new BigDecimal("50.00"),
                ReviewStatus.CRITICAL,
                TODAY_UTC.minusDays(2),
                10L,
                5L);
        ReviewTopicRow futureCritical = row(
                "Prisões",
                "Processo Penal",
                new BigDecimal("55.00"),
                ReviewStatus.CRITICAL,
                TODAY_UTC.plusDays(1),
                20L,
                11L);
        ReviewTopicRow todayAttention = row(
                "Controle Concentrado",
                "Constitucional",
                null,
                ReviewStatus.ATTENTION,
                TODAY_UTC,
                0L,
                0L);

        when(reviewScheduleRepository.findReviewRowsByUserId(USER_ID))
                .thenReturn(List.of(overdueCritical, todayAttention, futureCritical));

        ReviewsResponse onlyDueToday = service.list(USER_ID, null, true);
        assertThat(onlyDueToday.counts()).isEqualTo(new ReviewCountsResponse(1, 1, 0, 2));
        assertThat(onlyDueToday.items()).extracting(ReviewItemResponse::topicName)
                .containsExactly("Inquérito", "Controle Concentrado");

        ReviewsResponse criticalFilter = service.list(USER_ID, "critical", false);
        assertThat(criticalFilter.counts()).isEqualTo(new ReviewCountsResponse(2, 1, 0, 2));
        assertThat(criticalFilter.items()).extracting(ReviewItemResponse::topicName)
                .containsExactly("Inquérito", "Prisões");
        assertThat(criticalFilter.grouped().get(ReviewStatus.ATTENTION)).isEmpty();
        assertThat(criticalFilter.grouped().get(ReviewStatus.MASTERED)).isEmpty();

        assertThatThrownBy(() -> service.list(USER_ID, "INVALIDO", false))
                .isInstanceOf(BadRequestException.class);
    }

    private ReviewTopicRow row(
            String topicName,
            String subjectName,
            BigDecimal accuracyRate,
            ReviewStatus status,
            LocalDate nextReviewDate,
            long attempted,
            long correct) {
        return new ReviewTopicRow(
                UUID.randomUUID(),
                UUID.randomUUID(),
                topicName,
                "https://www.tecconcursos.com.br/s/Q1",
                UUID.randomUUID(),
                subjectName,
                "#DC2626",
                UUID.randomUUID(),
                "Polícia Federal",
                accuracyRate,
                status,
                NOW.minusSeconds(3600),
                nextReviewDate,
                attempted,
                correct);
    }
}
