package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@Tag("unit")
class StudyPlanMergeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T20:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final StudyPlanRepository studyPlanRepository = mock(StudyPlanRepository.class);
    private final SubjectRepository subjectRepository = mock(SubjectRepository.class);
    private final TopicRepository topicRepository = mock(TopicRepository.class);
    private final PlanLimitsPolicy planLimitsPolicy = mock(PlanLimitsPolicy.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final StudyPlanMergeService service =
            new StudyPlanMergeService(
                    studyPlanRepository,
                    subjectRepository,
                    topicRepository,
                    planLimitsPolicy,
                    clock);

    @Test
    void mergesSubjectsAndTopicsIgnoringCaseAccentsAndExtraSpacesWithConflictResolution() {
        StudyPlan pf = StudyPlan.create(USER_ID, "PF Agente", "Polícia Federal", null, true, NOW);
        StudyPlan prf = StudyPlan.create(USER_ID, "PRF", "Polícia Rodoviária", null, false, NOW);

        Subject pfPort = Subject.create(pf.getId(), USER_ID, "Língua Portuguesa", "#2563EB", 2, 0, NOW);
        Subject pfInfo = Subject.create(pf.getId(), USER_ID, "Informática", "#0EA5E9", 3, 1, NOW);

        Subject prfPort = Subject.create(prf.getId(), USER_ID, "  lingua   portuguesa ", "#DC2626", 3, 0, NOW);
        Subject prfTransito = Subject.create(prf.getId(), USER_ID, "Legislação de Trânsito", "#F59E0B", 3, 1, NOW);

        Topic pfPortTop1 = Topic.create(pfPort.getId(), USER_ID, "Interpretação de Texto", null, 0, NOW);
        Topic pfPortTop2 = Topic.create(pfPort.getId(), USER_ID, "Crase", "https://www.tecconcursos.com.br/s/Q1", 1, NOW);
        pfPortTop2.toggleCompleted(NOW);
        Topic pfInfoTop1 = Topic.create(pfInfo.getId(), USER_ID, "Redes de Computadores", null, 0, NOW);

        Topic prfPortTop1 = Topic.create(prfPort.getId(), USER_ID, "interpretacao   de texto", "https://www.qconcursos.com/q/99", 0, NOW);
        prfPortTop1.toggleCompleted(NOW);
        Topic prfPortTop3 = Topic.create(prfPort.getId(), USER_ID, "Concordância Verbal", null, 1, NOW);
        Topic prfTransitoTop1 = Topic.create(prfTransito.getId(), USER_ID, "CTB - Normas Gerais", null, 0, NOW);

        when(studyPlanRepository.findByIdAndUserId(pf.getId(), USER_ID)).thenReturn(Optional.of(pf));
        when(studyPlanRepository.findByIdAndUserId(prf.getId(), USER_ID)).thenReturn(Optional.of(prf));
        when(studyPlanRepository.findByUserIdAndActiveTrue(USER_ID)).thenReturn(Optional.of(pf));
        when(studyPlanRepository.saveAndFlush(any(StudyPlan.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        when(subjectRepository.findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(pf.getId(), USER_ID))
                .thenReturn(List.of(pfPort, pfInfo));
        when(subjectRepository.findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(prf.getId(), USER_ID))
                .thenReturn(List.of(prfPort, prfTransito));
        when(subjectRepository.saveAllAndFlush(any()))
                .thenAnswer(inv -> new ArrayList<>((List<Subject>) inv.getArgument(0)));

        when(topicRepository.findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(pfPort.getId(), USER_ID))
                .thenReturn(List.of(pfPortTop1, pfPortTop2));
        when(topicRepository.findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(pfInfo.getId(), USER_ID))
                .thenReturn(List.of(pfInfoTop1));
        when(topicRepository.findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(prfPort.getId(), USER_ID))
                .thenReturn(List.of(prfPortTop1, prfPortTop3));
        when(topicRepository.findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(prfTransito.getId(), USER_ID))
                .thenReturn(List.of(prfTransitoTop1));
        when(topicRepository.saveAllAndFlush(any()))
                .thenAnswer(inv -> new ArrayList<>((List<Topic>) inv.getArgument(0)));

        MergeStudyPlansRequest request = new MergeStudyPlansRequest(
                List.of(pf.getId(), prf.getId()),
                "PF + PRF Unificado",
                "Foco em carreiras policiais",
                LocalDate.of(2027, 3, 15),
                true);

        MergeStudyPlansResponse response = service.merge(USER_ID, request);

        assertThat(response.plan().name()).isEqualTo("PF + PRF Unificado");
        assertThat(response.plan().active()).isTrue();
        assertThat(pf.isActive()).isFalse();
        assertThat(response.sourcePlansCount()).isEqualTo(2);
        assertThat(response.mergedSubjectsCount()).isEqualTo(3);
        assertThat(response.mergedTopicsCount()).isEqualTo(5);
        assertThat(response.deduplicatedSubjectsCount()).isEqualTo(1);
        assertThat(response.deduplicatedTopicsCount()).isEqualTo(1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Subject>> subjectsCaptor = ArgumentCaptor.forClass(List.class);
        verify(subjectRepository).saveAllAndFlush(subjectsCaptor.capture());
        List<Subject> savedSubjects = subjectsCaptor.getValue();
        assertThat(savedSubjects).extracting(Subject::getName)
                .containsExactly("Língua Portuguesa", "Informática", "Legislação de Trânsito");
        assertThat(savedSubjects.get(0).getColorHex()).isEqualTo("#2563EB");
        assertThat(savedSubjects.get(0).getWeight()).isEqualTo(3);
        assertThat(savedSubjects.get(0).getCycleOrder()).isEqualTo(0);
        assertThat(savedSubjects.get(1).getCycleOrder()).isEqualTo(1);
        assertThat(savedSubjects.get(2).getCycleOrder()).isEqualTo(2);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Topic>> topicsCaptor = ArgumentCaptor.forClass(List.class);
        verify(topicRepository).saveAllAndFlush(topicsCaptor.capture());
        List<Topic> savedTopics = topicsCaptor.getValue();
        assertThat(savedTopics).hasSize(5);

        Topic mergedInterpretacao = savedTopics.get(0);
        assertThat(mergedInterpretacao.getName()).isEqualTo("Interpretação de Texto");
        assertThat(mergedInterpretacao.getExternalQuestionsUrl()).isEqualTo("https://www.qconcursos.com/q/99");
        assertThat(mergedInterpretacao.isCompleted()).isTrue();
        assertThat(mergedInterpretacao.getSortOrder()).isEqualTo(0);

        Topic mergedCrase = savedTopics.get(1);
        assertThat(mergedCrase.getName()).isEqualTo("Crase");
        assertThat(mergedCrase.isCompleted()).isTrue();
        assertThat(mergedCrase.getSortOrder()).isEqualTo(1);

        Topic mergedConcordancia = savedTopics.get(2);
        assertThat(mergedConcordancia.getName()).isEqualTo("Concordância Verbal");
        assertThat(mergedConcordancia.isCompleted()).isFalse();
        assertThat(mergedConcordancia.getSortOrder()).isEqualTo(2);
    }

    @Test
    void rejectsDuplicatePlanIdsAndMissingForeignPlanIds() {
        UUID planId = UUID.randomUUID();

        assertThatThrownBy(() -> service.merge(
                USER_ID,
                new MergeStudyPlansRequest(List.of(planId, planId), "Duplicado", null, null, false)))
                .isInstanceOf(BusinessRuleException.class);

        UUID otherPlanId = UUID.randomUUID();
        StudyPlan ownedPlan = StudyPlan.create(USER_ID, "Meu Edital", null, null, true, NOW);
        when(studyPlanRepository.findByIdAndUserId(planId, USER_ID)).thenReturn(Optional.of(ownedPlan));
        when(studyPlanRepository.findByIdAndUserId(otherPlanId, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.merge(
                USER_ID,
                new MergeStudyPlansRequest(List.of(planId, otherPlanId), "Mescla Inválida", null, null, false)))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
