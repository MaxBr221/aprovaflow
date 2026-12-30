package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.plan.Topic;
import com.aprovaflow.plan.TopicRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ManualReviewServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-29T18:00:00Z");
    private static final LocalDate TODAY_UTC = LocalDate.of(2026, 12, 29);

    private final TopicRepository topicRepository = mock(TopicRepository.class);
    private final ReviewScheduleRepository reviewScheduleRepository =
            mock(ReviewScheduleRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ManualReviewService service =
            new ManualReviewService(topicRepository, reviewScheduleRepository, clock);

    @Test
    void schedulesNewAndReschedulesExistingReviewPreservingAccuracyAndIsolation() {
        UUID studentId = UUID.randomUUID();
        UUID foreignStudentId = UUID.randomUUID();
        UUID topicId = UUID.randomUUID();
        Topic topic = Topic.create(UUID.randomUUID(), studentId, "Controle de Constitucionalidade", null, 0, NOW);

        when(topicRepository.findByIdAndUserId(topicId, studentId)).thenReturn(Optional.of(topic));
        when(topicRepository.findByIdAndUserId(topicId, foreignStudentId)).thenReturn(Optional.empty());
        when(reviewScheduleRepository.saveAndFlush(any(ReviewSchedule.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // 1. Primeiro agendamento manual -> cria sem accuracyRate, status padrão ATTENTION
        when(reviewScheduleRepository.findByTopicIdAndUserId(topicId, studentId))
                .thenReturn(Optional.empty());

        ReviewScheduleSummary created = service.schedule(
                studentId,
                new ScheduleManualReviewRequest(topicId, TODAY_UTC.plusDays(3), null));

        assertThat(created.topicId()).isEqualTo(topicId);
        assertThat(created.status()).isEqualTo(ReviewStatus.ATTENTION);
        assertThat(created.accuracyRate()).isNull();
        assertThat(created.nextReviewDate()).isEqualTo(TODAY_UTC.plusDays(3));

        // 2. Reagendamento manual em tópico existente -> preserva accuracyRate anterior e atualiza status/data
        ReviewSchedule existing = ReviewSchedule.create(
                topicId, studentId, new BigDecimal("85.00"), ReviewStatus.MASTERED, NOW.minusSeconds(3600), TODAY_UTC.plusDays(30), NOW);
        when(reviewScheduleRepository.findByTopicIdAndUserId(topicId, studentId))
                .thenReturn(Optional.of(existing));

        ReviewScheduleSummary updated = service.schedule(
                studentId,
                new ScheduleManualReviewRequest(topicId, TODAY_UTC, ReviewStatus.CRITICAL));

        assertThat(updated.status()).isEqualTo(ReviewStatus.CRITICAL);
        assertThat(updated.accuracyRate()).isEqualByComparingTo("85.00");
        assertThat(updated.nextReviewDate()).isEqualTo(TODAY_UTC);

        // 3. Data anterior a hoje (422) e tópico alheio (404)
        assertThatThrownBy(() -> service.schedule(
                studentId,
                new ScheduleManualReviewRequest(topicId, TODAY_UTC.minusDays(1), ReviewStatus.CRITICAL)))
                .isInstanceOf(BusinessRuleException.class);

        assertThatThrownBy(() -> service.schedule(
                foreignStudentId,
                new ScheduleManualReviewRequest(topicId, TODAY_UTC, ReviewStatus.CRITICAL)))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(reviewScheduleRepository, times(2)).saveAndFlush(any(ReviewSchedule.class));
    }
}
