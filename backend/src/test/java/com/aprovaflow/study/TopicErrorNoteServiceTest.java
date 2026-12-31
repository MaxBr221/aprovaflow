package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.plan.Topic;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class TopicErrorNoteServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-31T14:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID SUBJECT_ID = UUID.randomUUID();
    private static final UUID TOPIC_ID = UUID.randomUUID();

    private final TopicErrorNoteRepository errorNoteRepository = mock(TopicErrorNoteRepository.class);
    private final TopicRepository topicRepository = mock(TopicRepository.class);
    private final PlanLimitsPolicy planLimitsPolicy = mock(PlanLimitsPolicy.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private TopicErrorNoteService service;
    private Topic topic;

    @BeforeEach
    void setUp() {
        topic = Topic.create(SUBJECT_ID, USER_ID, "Crase", null, 0, NOW);
        when(topicRepository.findByIdAndUserId(TOPIC_ID, USER_ID)).thenReturn(Optional.of(topic));
        service = new TopicErrorNoteService(
                errorNoteRepository,
                topicRepository,
                planLimitsPolicy,
                clock);
    }

    @Test
    void createsUpdatesTogglesResolvedAndDeletesErrorNoteWithinPlanLimits() {
        when(errorNoteRepository.countByUserId(USER_ID)).thenReturn(3L);
        when(errorNoteRepository.saveAndFlush(any(TopicErrorNote.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        TopicErrorNoteResponse created = service.create(
                USER_ID,
                TOPIC_ID,
                new SaveTopicErrorNoteRequest(
                        "  Não usar crase antes de verbo  ",
                        "Errei questão da FGV sobre infinitivo.",
                        "https://www.tecconcursos.com.br/questoes/123"));

        verify(planLimitsPolicy).requireErrorNoteCreationAllowed(USER_ID, 3L);
        assertThat(created.topicId()).isEqualTo(TOPIC_ID);
        assertThat(created.summary()).isEqualTo("Não usar crase antes de verbo");
        assertThat(created.details()).isEqualTo("Errei questão da FGV sobre infinitivo.");
        assertThat(created.questionUrl()).isEqualTo("https://www.tecconcursos.com.br/questoes/123");
        assertThat(created.resolved()).isFalse();
        assertThat(created.resolvedAt()).isNull();

        TopicErrorNote stored = TopicErrorNote.create(
                TOPIC_ID,
                USER_ID,
                created.summary(),
                created.details(),
                created.questionUrl(),
                NOW);
        when(errorNoteRepository.findByIdAndUserId(stored.getId(), USER_ID))
                .thenReturn(Optional.of(stored));

        TopicErrorNoteResponse updated = service.update(
                USER_ID,
                stored.getId(),
                new SaveTopicErrorNoteRequest("Crase antes de verbo no infinitivo", null, ""));
        assertThat(updated.summary()).isEqualTo("Crase antes de verbo no infinitivo");
        assertThat(updated.questionUrl()).isNull();

        TopicErrorNoteResponse resolved = service.toggleResolved(USER_ID, stored.getId());
        assertThat(resolved.resolved()).isTrue();
        assertThat(resolved.resolvedAt()).isEqualTo(NOW);

        TopicErrorNoteResponse reopened = service.toggleResolved(USER_ID, stored.getId());
        assertThat(reopened.resolved()).isFalse();
        assertThat(reopened.resolvedAt()).isNull();

        service.delete(USER_ID, stored.getId());
        verify(errorNoteRepository).delete(stored);
    }

    @Test
    void validatesTopicOwnershipSummaryAndInvalidQuestionUrl() {
        when(topicRepository.findByIdAndUserId(TOPIC_ID, USER_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.create(
                USER_ID,
                TOPIC_ID,
                new SaveTopicErrorNoteRequest("Resumo", null, null)))
                .isInstanceOf(ResourceNotFoundException.class);

        when(topicRepository.findByIdAndUserId(TOPIC_ID, USER_ID)).thenReturn(Optional.of(topic));
        assertThatThrownBy(() -> service.create(
                USER_ID,
                TOPIC_ID,
                new SaveTopicErrorNoteRequest("   ", null, null)))
                .isInstanceOf(BusinessRuleException.class);

        assertThatThrownBy(() -> service.create(
                USER_ID,
                TOPIC_ID,
                new SaveTopicErrorNoteRequest("Pegadinha", null, "ftp://invalido")))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void buildsOverviewWithCountsAndFreeQuota() {
        TopicErrorNoteRow pendingRow = new TopicErrorNoteRow(
                UUID.randomUUID(),
                TOPIC_ID,
                "Crase",
                SUBJECT_ID,
                "Português",
                "#2563EB",
                "Resumo erro 1",
                "Detalhe 1",
                null,
                false,
                null,
                NOW,
                NOW);
        TopicErrorNoteRow resolvedRow = new TopicErrorNoteRow(
                UUID.randomUUID(),
                TOPIC_ID,
                "Crase",
                SUBJECT_ID,
                "Português",
                "#2563EB",
                "Resumo erro 2",
                null,
                null,
                true,
                NOW,
                NOW,
                NOW);

        when(errorNoteRepository.findRowsByUserId(USER_ID, null))
                .thenReturn(List.of(pendingRow, resolvedRow));
        when(errorNoteRepository.countByUserId(USER_ID)).thenReturn(2L);
        when(planLimitsPolicy.maxErrorNotesFor(USER_ID)).thenReturn(10);

        TopicErrorNotesOverviewResponse overview = service.listOverview(USER_ID, null, false);
        assertThat(overview.items()).hasSize(1);
        assertThat(overview.items().getFirst().summary()).isEqualTo("Resumo erro 1");
        assertThat(overview.totalCount()).isEqualTo(2L);
        assertThat(overview.pendingCount()).isEqualTo(1L);
        assertThat(overview.maxNotes()).isEqualTo(10);
        assertThat(overview.canCreateMore()).isTrue();
    }

    @Test
    void createsClozeCardWithAnswerAndRunsSm2ProgressionAcrossRatings() {
        when(errorNoteRepository.countByUserId(USER_ID)).thenReturn(0L);
        when(errorNoteRepository.saveAndFlush(any(TopicErrorNote.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        TopicErrorNoteResponse created = service.create(
                USER_ID,
                TOPIC_ID,
                new SaveTopicErrorNoteRequest(
                        "Prazo do mandado de segurança é de {{120 dias}}.",
                        "Lei 12.016/2009, art. 23.",
                        null,
                        FlashcardType.CLOZE,
                        "120 dias"));

        verify(planLimitsPolicy).requireErrorNoteCardTypeAllowed(USER_ID, FlashcardType.CLOZE);
        assertThat(created.cardType()).isEqualTo(FlashcardType.CLOZE);
        assertThat(created.answer()).isEqualTo("120 dias");
        assertThat(created.repetitions()).isZero();
        assertThat(created.intervalDays()).isZero();
        assertThat(created.easeFactor()).isEqualByComparingTo(new BigDecimal("2.50"));
        assertThat(created.nextReviewDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(created.dueToday()).isTrue();

        TopicErrorNote stored = TopicErrorNote.create(
                TOPIC_ID,
                USER_ID,
                created.summary(),
                created.details(),
                null,
                FlashcardType.CLOZE,
                "120 dias",
                NOW);
        when(errorNoteRepository.findByIdAndUserId(stored.getId(), USER_ID))
                .thenReturn(Optional.of(stored));

        TopicErrorNoteResponse good1 = service.reviewFlashcard(
                USER_ID, stored.getId(), new ReviewFlashcardRequest(FlashcardRating.GOOD));
        assertThat(good1.repetitions()).isEqualTo(1);
        assertThat(good1.intervalDays()).isEqualTo(1);
        assertThat(good1.nextReviewDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(good1.dueToday()).isFalse();

        TopicErrorNoteResponse good2 = service.reviewFlashcard(
                USER_ID, stored.getId(), new ReviewFlashcardRequest(FlashcardRating.GOOD));
        assertThat(good2.repetitions()).isEqualTo(2);
        assertThat(good2.intervalDays()).isEqualTo(6);

        TopicErrorNoteResponse easy3 = service.reviewFlashcard(
                USER_ID, stored.getId(), new ReviewFlashcardRequest(FlashcardRating.EASY));
        assertThat(easy3.repetitions()).isEqualTo(3);
        assertThat(easy3.intervalDays()).isGreaterThan(6);
        assertThat(easy3.easeFactor()).isGreaterThan(new BigDecimal("2.50"));

        TopicErrorNoteResponse againReset = service.reviewFlashcard(
                USER_ID, stored.getId(), new ReviewFlashcardRequest(FlashcardRating.AGAIN));
        assertThat(againReset.repetitions()).isZero();
        assertThat(againReset.lapses()).isEqualTo(1);
        assertThat(againReset.intervalDays()).isZero();
        assertThat(againReset.nextReviewDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(againReset.dueToday()).isTrue();
        assertThat(againReset.resolved()).isFalse();

        TopicErrorNoteResponse masteredDone = service.reviewFlashcard(
                USER_ID, stored.getId(), new ReviewFlashcardRequest(FlashcardRating.DONE));
        assertThat(masteredDone.resolved()).isTrue();
        assertThat(masteredDone.resolvedAt()).isEqualTo(NOW);
        assertThat(masteredDone.dueToday()).isFalse();
        assertThat(masteredDone.lastReviewedAt()).isEqualTo(NOW);
    }

    @Test
    void rejectsClozeCardWithoutMarkersAndFiltersDueCardsInOverview() {
        assertThatThrownBy(() -> service.create(
                USER_ID,
                TOPIC_ID,
                new SaveTopicErrorNoteRequest(
                        "Texto sem lacuna marcada",
                        null,
                        null,
                        FlashcardType.CLOZE,
                        null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("{{");

        LocalDate todayUtc = LocalDate.of(2026, 12, 31);
        TopicErrorNoteRow dueRow = new TopicErrorNoteRow(
                UUID.randomUUID(),
                TOPIC_ID,
                "Crase",
                SUBJECT_ID,
                "Português",
                "#2563EB",
                "Card vencido",
                "Detalhe",
                null,
                false,
                null,
                NOW,
                NOW,
                FlashcardType.BASIC,
                "Gabarito B",
                new BigDecimal("2.50"),
                0,
                0,
                0,
                todayUtc,
                null);
        TopicErrorNoteRow futureRow = new TopicErrorNoteRow(
                UUID.randomUUID(),
                TOPIC_ID,
                "Crase",
                SUBJECT_ID,
                "Português",
                "#2563EB",
                "Card futuro",
                null,
                null,
                false,
                null,
                NOW,
                NOW,
                FlashcardType.BASIC,
                null,
                new BigDecimal("2.50"),
                6,
                2,
                0,
                todayUtc.plusDays(6),
                NOW);

        when(errorNoteRepository.findRowsByUserId(USER_ID, null))
                .thenReturn(List.of(dueRow, futureRow));
        when(errorNoteRepository.countByUserId(USER_ID)).thenReturn(2L);
        when(planLimitsPolicy.maxErrorNotesFor(USER_ID)).thenReturn(null);

        TopicErrorNotesOverviewResponse overview = service.listOverview(USER_ID, null, false, true);
        assertThat(overview.items()).hasSize(1);
        assertThat(overview.items().getFirst().summary()).isEqualTo("Card vencido");
        assertThat(overview.pendingCount()).isEqualTo(2L);
        assertThat(overview.dueCount()).isEqualTo(1L);
    }
}
