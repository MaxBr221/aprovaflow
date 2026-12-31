package com.aprovaflow.mockexam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.plan.StudyPlan;
import com.aprovaflow.plan.StudyPlanRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class MockExamServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T15:00:00Z");

    private final MockExamRepository mockExamRepository = mock(MockExamRepository.class);
    private final StudyPlanRepository studyPlanRepository = mock(StudyPlanRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final MockExamService service =
            new MockExamService(mockExamRepository, studyPlanRepository, clock);

    private UUID studentAId;
    private UUID studentBId;
    private StudyPlan planActiveA;
    private StudyPlan planSecondaryA;
    private final List<MockExam> store = new ArrayList<>();

    @BeforeEach
    void setUp() {
        studentAId = UUID.randomUUID();
        studentBId = UUID.randomUUID();
        planActiveA = StudyPlan.create(
                studentAId,
                "Polícia Federal",
                "Agente",
                LocalDate.of(2027, 2, 10),
                true,
                NOW);
        planSecondaryA = StudyPlan.create(
                studentAId,
                "PRF",
                null,
                null,
                false,
                NOW.minusSeconds(60));
        store.clear();

        when(studyPlanRepository.findByIdAndUserId(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID planId = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return List.of(planActiveA, planSecondaryA).stream()
                            .filter(p -> p.getId().equals(planId) && p.getUserId().equals(userId))
                            .findFirst();
                });
        when(studyPlanRepository.findByUserIdAndActiveTrue(studentAId))
                .thenReturn(Optional.of(planActiveA));
        when(studyPlanRepository.findByUserIdAndActiveTrue(studentBId))
                .thenReturn(Optional.empty());
        when(studyPlanRepository.findAllByUserIdOrderByActiveDescCreatedAtDescIdDesc(studentBId))
                .thenReturn(List.of());

        when(mockExamRepository.saveAndFlush(any(MockExam.class)))
                .thenAnswer(inv -> {
                    MockExam entity = inv.getArgument(0);
                    store.removeIf(item -> item.getId().equals(entity.getId()));
                    store.add(entity);
                    return entity;
                });
        when(mockExamRepository.findByIdAndUserId(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return store.stream()
                            .filter(item -> item.getId().equals(id) && item.getUserId().equals(userId))
                            .findFirst();
                });
        when(mockExamRepository.findAllByUserIdAndPlanIdOrderByTakenOnAscCreatedAtAscIdAsc(
                any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID userId = inv.getArgument(0);
                    UUID planId = inv.getArgument(1);
                    return store.stream()
                            .filter(item -> item.getUserId().equals(userId) && item.getPlanId().equals(planId))
                            .sorted(Comparator.comparing(MockExam::getTakenOn)
                                    .thenComparing(MockExam::getCreatedAt)
                                    .thenComparing(MockExam::getId))
                            .toList();
                });
    }

    @Test
    void computesOverviewKpisDaysUntilExamAndCrudRecalculationChronologically() {
        MockExamResponse older = service.create(
                studentAId,
                new SaveMockExamRequest(
                        planActiveA.getId(),
                        "Simulado #1",
                        LocalDate.of(2026, 12, 10),
                        MockExamScoringMode.CEBRASPE,
                        null,
                        100,
                        60,
                        20,
                        20,
                        240,
                        null));
        MockExamResponse latest = service.create(
                studentAId,
                new SaveMockExamRequest(
                        planActiveA.getId(),
                        "Simulado #2",
                        LocalDate.of(2026, 12, 28),
                        MockExamScoringMode.CUSTOM,
                        new BigDecimal("0.25"),
                        100,
                        80,
                        12,
                        8,
                        220,
                        "Melhoria em Direito Penal"));

        MockExamOverviewResponse overview = service.listOverview(studentAId, null);

        assertThat(overview.planId()).isEqualTo(planActiveA.getId());
        assertThat(overview.planName()).isEqualTo("Polícia Federal");
        assertThat(overview.planExamDate()).isEqualTo(LocalDate.of(2027, 2, 10));
        // De 2026-12-30 até 2027-02-10 = 42 dias
        assertThat(overview.daysUntilExam()).isEqualTo(42L);
        assertThat(overview.totalMockExams()).isEqualTo(2);
        // older: 40.00 (40.00%), latest: 77.00 (77.00%) -> média 58.50%, delta +37.00
        assertThat(overview.latestNetScore()).isEqualByComparingTo("77.00");
        assertThat(overview.bestNetScore()).isEqualByComparingTo("77.00");
        assertThat(overview.averageNetPercentage()).isEqualByComparingTo("58.50");
        assertThat(overview.scoreDeltaSinceFirst()).isEqualByComparingTo("37.00");
        assertThat(overview.items()).extracting(MockExamResponse::id)
                .containsExactly(older.id(), latest.id());

        // Atualiza older para 70/100 no critério Múltipla Escolha -> média e delta recalculam
        MockExamResponse updatedOlder = service.update(
                studentAId,
                older.id(),
                new SaveMockExamRequest(
                        planActiveA.getId(),
                        "Simulado #1 Revisado",
                        LocalDate.of(2026, 12, 10),
                        MockExamScoringMode.MULTIPLE_CHOICE,
                        null,
                        100,
                        70,
                        30,
                        0,
                        240,
                        "Gabarito corrigido"));
        assertThat(updatedOlder.netScore()).isEqualByComparingTo("70.00");

        MockExamOverviewResponse afterUpdate = service.listOverview(studentAId, planActiveA.getId());
        assertThat(afterUpdate.averageNetPercentage()).isEqualByComparingTo("73.50");
        assertThat(afterUpdate.scoreDeltaSinceFirst()).isEqualByComparingTo("7.00");

        // Exclusão funciona e estudante sem editais recebe visão vazia sem erro
        service.delete(studentAId, older.id());
        verify(mockExamRepository).delete(any(MockExam.class));

        // Estudante sem edital ativo cai para o fallback de edital mais recente (planSecondaryA)
        when(studyPlanRepository.findByUserIdAndActiveTrue(studentAId)).thenReturn(Optional.empty());
        when(studyPlanRepository.findAllByUserIdOrderByActiveDescCreatedAtDescIdDesc(studentAId))
                .thenReturn(List.of(planSecondaryA));
        MockExamOverviewResponse fallbackPlan = service.listOverview(studentAId, null);
        assertThat(fallbackPlan.planId()).isEqualTo(planSecondaryA.getId());
        assertThat(fallbackPlan.planName()).isEqualTo("PRF");
        assertThat(fallbackPlan.daysUntilExam()).isNull();

        MockExamOverviewResponse emptyStudent = service.listOverview(studentBId, null);
        assertThat(emptyStudent.planId()).isNull();
        assertThat(emptyStudent.totalMockExams()).isZero();
        assertThat(emptyStudent.items()).isEmpty();
    }

    @Test
    void enforcesUserIsolationReturning404ForForeignPlansAndMockExams() {
        MockExamResponse created = service.create(
                studentAId,
                new SaveMockExamRequest(
                        planActiveA.getId(),
                        "Simulado A",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.CEBRASPE,
                        null,
                        50,
                        35,
                        10,
                        5,
                        null,
                        null));

        assertThatThrownBy(() -> service.listOverview(studentBId, planActiveA.getId()))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> service.create(
                studentBId,
                new SaveMockExamRequest(
                        planActiveA.getId(),
                        "Invasão",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.CEBRASPE,
                        null,
                        50,
                        35,
                        10,
                        5,
                        null,
                        null)))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> service.update(
                studentBId,
                created.id(),
                new SaveMockExamRequest(
                        planActiveA.getId(),
                        "Invasão",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.CEBRASPE,
                        null,
                        50,
                        35,
                        10,
                        5,
                        null,
                        null)))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> service.delete(studentBId, created.id()))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(mockExamRepository, never()).delete(any(MockExam.class));
    }
}
