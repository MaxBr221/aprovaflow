package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class SubjectServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-27T14:20:00Z");
    private static final UUID STUDENT_A = UUID.randomUUID();
    private static final UUID STUDENT_B = UUID.randomUUID();

    private final Map<UUID, StudyPlan> plansStore = new LinkedHashMap<>();
    private final Map<UUID, Subject> subjectsStore = new LinkedHashMap<>();

    private final StudyPlanRepository studyPlanRepository = mock(StudyPlanRepository.class);
    private final SubjectRepository subjectRepository = mock(SubjectRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private SubjectService service;
    private StudyPlan planA1;
    private StudyPlan planA2;
    private StudyPlan planB1;

    @BeforeEach
    void setUp() {
        plansStore.clear();
        subjectsStore.clear();

        when(studyPlanRepository.findByIdAndUserId(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID planId = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return Optional.ofNullable(plansStore.get(planId))
                            .filter(plan -> plan.getUserId().equals(userId));
                });

        when(subjectRepository.save(any(Subject.class))).thenAnswer(inv -> {
            Subject subject = inv.getArgument(0);
            subjectsStore.put(subject.getId(), subject);
            return subject;
        });
        when(subjectRepository.saveAndFlush(any(Subject.class))).thenAnswer(inv -> {
            Subject subject = inv.getArgument(0);
            subjectsStore.put(subject.getId(), subject);
            return subject;
        });
        when(subjectRepository.saveAll(any())).thenAnswer(inv -> {
            Iterable<Subject> iterable = inv.getArgument(0);
            for (Subject s : iterable) {
                subjectsStore.put(s.getId(), s);
            }
            return iterable;
        });
        when(subjectRepository.saveAllAndFlush(any())).thenAnswer(inv -> {
            List<Subject> list = inv.getArgument(0);
            for (Subject s : list) {
                subjectsStore.put(s.getId(), s);
            }
            return list;
        });
        doAnswer(inv -> {
            Subject subject = inv.getArgument(0);
            subjectsStore.remove(subject.getId());
            return null;
        }).when(subjectRepository).delete(any(Subject.class));
        when(subjectRepository.findByIdAndPlanIdAndUserId(any(UUID.class), any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID subjectId = inv.getArgument(0);
                    UUID planId = inv.getArgument(1);
                    UUID userId = inv.getArgument(2);
                    return Optional.ofNullable(subjectsStore.get(subjectId))
                            .filter(s -> s.getPlanId().equals(planId) && s.getUserId().equals(userId));
                });
        when(subjectRepository.findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID planId = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return subjectsStore.values().stream()
                            .filter(s -> s.getPlanId().equals(planId) && s.getUserId().equals(userId))
                            .sorted(Comparator.comparingInt(Subject::getCycleOrder)
                                    .thenComparing(Subject::getId))
                            .toList();
                });

        planA1 = savePlan(StudyPlan.create(STUDENT_A, "Polícia Federal", null, null, true, NOW.minusSeconds(60)));
        planA2 = savePlan(StudyPlan.create(STUDENT_A, "PRF", null, null, false, NOW.minusSeconds(30)));
        planB1 = savePlan(StudyPlan.create(STUDENT_B, "TJ-SP", null, null, true, NOW.minusSeconds(30)));

        service = new SubjectService(studyPlanRepository, subjectRepository, clock);
    }

    @Test
    void createsSubjectsAppendingToCycleAndEnforcesPlanAndStudentOwnershipOnRead() {
        SubjectResponse first = service.create(
                STUDENT_A,
                planA1.getId(),
                new SaveSubjectRequest("  Direito Constitucional  ", "#7c3aed", 3));
        SubjectResponse second = service.create(
                STUDENT_A,
                planA1.getId(),
                new SaveSubjectRequest("Direito Administrativo", "#0EA5E9", 2));

        assertThat(first.planId()).isEqualTo(planA1.getId());
        assertThat(first.name()).isEqualTo("Direito Constitucional");
        assertThat(first.colorHex()).isEqualTo("#7C3AED");
        assertThat(first.weight()).isEqualTo(3);
        assertThat(first.cycleOrder()).isZero();

        assertThat(second.cycleOrder()).isEqualTo(1);

        List<SubjectResponse> listed = service.list(STUDENT_A, planA1.getId());
        assertThat(listed).extracting(SubjectResponse::id).containsExactly(first.id(), second.id());
        assertThat(listed).extracting(SubjectResponse::cycleOrder).containsExactly(0, 1);

        SubjectResponse fetched = service.getById(STUDENT_A, planA1.getId(), first.id());
        assertThat(fetched).isEqualTo(first);

        // Matéria existe para STUDENT_A em planA1, mas consultar via planA2 deve retornar 404
        assertThatThrownBy(() -> service.getById(STUDENT_A, planA2.getId(), first.id()))
                .isInstanceOf(ResourceNotFoundException.class);

        // Outro estudante tentando listar, criar ou buscar no edital de STUDENT_A recebe 404
        assertThatThrownBy(() -> service.list(STUDENT_B, planA1.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.create(
                STUDENT_B, planA1.getId(), new SaveSubjectRequest("Penal", "#DC2626", 3)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getById(STUDENT_B, planB1.getId(), first.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updatesDetailsPreservingCycleOrderAndCompactsRemainingOrdersOnDelete() {
        SubjectResponse s0 = service.create(
                STUDENT_A, planA1.getId(), new SaveSubjectRequest("Português", "#2563EB", 3));
        SubjectResponse s1 = service.create(
                STUDENT_A, planA1.getId(), new SaveSubjectRequest("Constitucional", "#7C3AED", 2));
        SubjectResponse s2 = service.create(
                STUDENT_A, planA1.getId(), new SaveSubjectRequest("Informática", "#10B981", 1));

        SubjectResponse updatedS1 = service.update(
                STUDENT_A,
                planA1.getId(),
                s1.id(),
                new SaveSubjectRequest("  Direito Constitucional  ", "#dc2626", 3));

        assertThat(updatedS1.name()).isEqualTo("Direito Constitucional");
        assertThat(updatedS1.colorHex()).isEqualTo("#DC2626");
        assertThat(updatedS1.weight()).isEqualTo(3);
        assertThat(updatedS1.cycleOrder()).isEqualTo(1);

        // Remover a matéria do meio (s1) compacta [s0, s2] para [0, 1] e próxima criação entra em 2
        service.delete(STUDENT_A, planA1.getId(), s1.id());

        List<SubjectResponse> afterDelete = service.list(STUDENT_A, planA1.getId());
        assertThat(afterDelete).extracting(SubjectResponse::id).containsExactly(s0.id(), s2.id());
        assertThat(afterDelete).extracting(SubjectResponse::cycleOrder).containsExactly(0, 1);

        SubjectResponse s3 = service.create(
                STUDENT_A, planA1.getId(), new SaveSubjectRequest("Penal", "#EA580C", 3));
        assertThat(s3.cycleOrder()).isEqualTo(2);

        // Cross-plan e cross-student retornam 404 sem alterar estado
        assertThatThrownBy(() -> service.update(
                STUDENT_A, planA2.getId(), s0.id(), new SaveSubjectRequest("X", "#000000", 1)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(STUDENT_A, planA2.getId(), s0.id()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(STUDENT_B, planA1.getId(), s0.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void reordersCycleWithExactPermutationAndRejectsDuplicatesMissingOrForeignSubjects() {
        SubjectResponse s0 = service.create(
                STUDENT_A, planA1.getId(), new SaveSubjectRequest("Português", "#2563EB", 3));
        SubjectResponse s1 = service.create(
                STUDENT_A, planA1.getId(), new SaveSubjectRequest("Constitucional", "#7C3AED", 3));
        SubjectResponse s2 = service.create(
                STUDENT_A, planA1.getId(), new SaveSubjectRequest("Administrativo", "#0EA5E9", 2));
        SubjectResponse otherPlanSubject = service.create(
                STUDENT_A, planA2.getId(), new SaveSubjectRequest("Trânsito", "#F59E0B", 3));

        List<SubjectResponse> reordered = service.reorder(
                STUDENT_A,
                planA1.getId(),
                new ReorderSubjectsRequest(List.of(s2.id(), s0.id(), s1.id())));

        assertThat(reordered).extracting(SubjectResponse::id)
                .containsExactly(s2.id(), s0.id(), s1.id());
        assertThat(reordered).extracting(SubjectResponse::cycleOrder)
                .containsExactly(0, 1, 2);
        assertThat(service.list(STUDENT_A, planA1.getId()))
                .extracting(SubjectResponse::id)
                .containsExactly(s2.id(), s0.id(), s1.id());

        // Permutações inválidas (faltando item, duplicada ou com ID de outro edital) -> 422 sem mutação
        assertThatThrownBy(() -> service.reorder(
                STUDENT_A, planA1.getId(), new ReorderSubjectsRequest(List.of(s2.id(), s0.id()))))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> service.reorder(
                STUDENT_A, planA1.getId(), new ReorderSubjectsRequest(List.of(s2.id(), s2.id(), s0.id()))))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> service.reorder(
                STUDENT_A,
                planA1.getId(),
                new ReorderSubjectsRequest(List.of(s2.id(), s0.id(), otherPlanSubject.id()))))
                .isInstanceOf(BusinessRuleException.class);

        // Ordem permanece intacta após tentativas rejeitadas
        assertThat(service.list(STUDENT_A, planA1.getId()))
                .extracting(SubjectResponse::id)
                .containsExactly(s2.id(), s0.id(), s1.id());

        // Isolamento 404 para edital de outro estudante
        assertThatThrownBy(() -> service.reorder(
                STUDENT_B, planA1.getId(), new ReorderSubjectsRequest(List.of(s2.id(), s0.id(), s1.id()))))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private StudyPlan savePlan(StudyPlan plan) {
        plansStore.put(plan.getId(), plan);
        return plan;
    }
}
