package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

@Tag("unit")
class StudyPlanServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T23:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final StudyPlanRepository studyPlanRepository = mock(StudyPlanRepository.class);
    private final PlanLimitsPolicy planLimitsPolicy = mock(PlanLimitsPolicy.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final StudyPlanService service =
            new StudyPlanService(studyPlanRepository, planLimitsPolicy, clock);

    @Test
    void autoActivatesFirstPlanWhenNoActivePlanExistsAndKeepsSubsequentPlansInactive() {
        when(studyPlanRepository.existsByUserIdAndActiveTrue(USER_ID)).thenReturn(false, true);
        when(studyPlanRepository.saveAndFlush(any(StudyPlan.class))).thenAnswer(inv -> inv.getArgument(0));

        StudyPlanResponse first = service.create(
                USER_ID,
                new SaveStudyPlanRequest("Polícia Federal", "Agente", LocalDate.of(2027, 6, 1)));
        StudyPlanResponse second = service.create(
                USER_ID,
                new SaveStudyPlanRequest("PRF", null, null));

        assertThat(first.active()).isTrue();
        assertThat(first.name()).isEqualTo("Polícia Federal");
        assertThat(second.active()).isFalse();
        assertThat(second.name()).isEqualTo("PRF");
    }

    @Test
    void activatesTargetPlanFlushingDeactivationOfPreviousActiveFirstAndIsIdempotent() {
        StudyPlan previousActive = StudyPlan.create(USER_ID, "Antigo", null, null, true, NOW.minusSeconds(300));
        StudyPlan targetInactive = StudyPlan.create(USER_ID, "Novo", null, null, false, NOW.minusSeconds(100));

        when(studyPlanRepository.findByIdAndUserId(targetInactive.getId(), USER_ID))
                .thenReturn(Optional.of(targetInactive));
        when(studyPlanRepository.findByUserIdAndActiveTrue(USER_ID))
                .thenReturn(Optional.of(previousActive));
        when(studyPlanRepository.saveAndFlush(any(StudyPlan.class))).thenAnswer(inv -> inv.getArgument(0));

        StudyPlanResponse response = service.activate(USER_ID, targetInactive.getId());

        assertThat(response.active()).isTrue();
        assertThat(previousActive.isActive()).isFalse();

        InOrder order = inOrder(studyPlanRepository);
        order.verify(studyPlanRepository).saveAndFlush(previousActive);
        order.verify(studyPlanRepository).saveAndFlush(targetInactive);

        // Idempotência quando o alvo já está ativo
        when(studyPlanRepository.findByUserIdAndActiveTrue(USER_ID))
                .thenReturn(Optional.of(targetInactive));
        StudyPlanResponse idempotent = service.activate(USER_ID, targetInactive.getId());
        assertThat(idempotent.active()).isTrue();
    }

    @Test
    void updatesDetailsPreservingActiveStateAndThrows404ForUnownedOrMissingPlans() {
        StudyPlan activePlan = StudyPlan.create(USER_ID, "Original", "Desc", null, true, NOW.minusSeconds(60));
        when(studyPlanRepository.findByIdAndUserId(activePlan.getId(), USER_ID))
                .thenReturn(Optional.of(activePlan));

        StudyPlanResponse updated = service.update(
                USER_ID,
                activePlan.getId(),
                new SaveStudyPlanRequest("Atualizado", "  ", LocalDate.of(2027, 10, 15)));

        assertThat(updated.name()).isEqualTo("Atualizado");
        assertThat(updated.description()).isNull();
        assertThat(updated.examDate()).isEqualTo(LocalDate.of(2027, 10, 15));
        assertThat(updated.active()).isTrue();
        assertThat(updated.updatedAt()).isEqualTo(NOW);

        UUID foreignPlanId = UUID.randomUUID();
        when(studyPlanRepository.findByIdAndUserId(foreignPlanId, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getById(USER_ID, foreignPlanId))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.update(
                USER_ID, foreignPlanId, new SaveStudyPlanRequest("X", null, null)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.activate(USER_ID, foreignPlanId))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(USER_ID, foreignPlanId))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(studyPlanRepository, never()).delete(any());
    }
}
