package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BadRequestException;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

@Tag("unit")
class StudyPlanTemplateServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T23:30:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final StudyPlanRepository studyPlanRepository = mock(StudyPlanRepository.class);
    private final SubjectRepository subjectRepository = mock(SubjectRepository.class);
    private final TopicRepository topicRepository = mock(TopicRepository.class);
    private final PlanLimitsPolicy planLimitsPolicy = mock(PlanLimitsPolicy.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final StudyPlanTemplateService service = new StudyPlanTemplateService(
            studyPlanRepository,
            subjectRepository,
            topicRepository,
            planLimitsPolicy,
            clock);

    @Test
    void createsPlanSubjectsAndTopicsForAllThreeTemplatesWithValidCycleAndSortOrders() {
        when(studyPlanRepository.existsByUserIdAndActiveTrue(USER_ID)).thenReturn(false, true, true, true, true, true, true, true);
        when(studyPlanRepository.saveAndFlush(any(StudyPlan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(subjectRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(topicRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));

        StudyPlanResponse policial = service.createFromTemplate(USER_ID, "  policial  ");
        StudyPlanResponse tribunais = service.createFromTemplate(USER_ID, "TRIBUNAIS");
        StudyPlanResponse administrativo = service.createFromTemplate(USER_ID, "Administrativo");
        StudyPlanResponse inss = service.createFromTemplate(USER_ID, "inss");
        StudyPlanResponse bancos = service.createFromTemplate(USER_ID, "BANCOS");
        StudyPlanResponse fiscal = service.createFromTemplate(USER_ID, "fiscal");
        StudyPlanResponse oab = service.createFromTemplate(USER_ID, "OAB");
        StudyPlanResponse enem = service.createFromTemplate(USER_ID, "enem");

        assertThat(policial.active()).isTrue();
        assertThat(policial.name()).containsIgnoringCase("Policia");
        assertThat(tribunais.active()).isFalse();
        assertThat(tribunais.name()).containsIgnoringCase("Tribunais");
        assertThat(administrativo.active()).isFalse();
        assertThat(administrativo.name()).containsIgnoringCase("Administrativ");
        assertThat(inss.name()).containsIgnoringCase("INSS");
        assertThat(bancos.name()).containsIgnoringCase("Banc");
        assertThat(fiscal.name()).containsIgnoringCase("Fisca");
        assertThat(oab.name()).containsIgnoringCase("OAB");
        assertThat(enem.name()).containsIgnoringCase("ENEM");
    }

    @Test
    void persistsParentBeforeChildrenWithSequentialZeroBasedOrders() {
        when(studyPlanRepository.existsByUserIdAndActiveTrue(USER_ID)).thenReturn(false);
        when(studyPlanRepository.saveAndFlush(any(StudyPlan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(subjectRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(topicRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));

        StudyPlanResponse created = service.createFromTemplate(USER_ID, "POLICIAL");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Subject>> subjectsCaptor = ArgumentCaptor.forClass(List.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Topic>> topicsCaptor = ArgumentCaptor.forClass(List.class);

        InOrder inOrder = inOrder(studyPlanRepository, subjectRepository, topicRepository);
        inOrder.verify(studyPlanRepository).saveAndFlush(any(StudyPlan.class));
        inOrder.verify(subjectRepository).saveAllAndFlush(subjectsCaptor.capture());
        inOrder.verify(topicRepository).saveAllAndFlush(topicsCaptor.capture());

        List<Subject> savedSubjects = subjectsCaptor.getValue();
        List<Topic> savedTopics = topicsCaptor.getValue();

        assertThat(savedSubjects).hasSizeGreaterThanOrEqualTo(5);
        assertThat(savedSubjects).allMatch(s ->
                s.getPlanId().equals(created.id())
                        && s.getUserId().equals(USER_ID)
                        && s.getWeight() >= 1 && s.getWeight() <= 3
                        && s.getColorHex().matches("^#[0-9A-F]{6}$"));
        assertThat(savedSubjects).extracting(Subject::getCycleOrder)
                .containsExactlyElementsOf(IntStream.range(0, savedSubjects.size()).boxed().toList());

        assertThat(savedTopics).hasSizeGreaterThanOrEqualTo(15);
        assertThat(savedTopics).allMatch(t ->
                t.getUserId().equals(USER_ID) && !t.isCompleted() && t.getExternalQuestionsUrl() == null);
    }

    @Test
    void rejectsUnknownOrBlankTemplateTypeWith400BadRequest() {
        assertThatThrownBy(() -> service.createFromTemplate(USER_ID, "DIPLOMATA"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.createFromTemplate(USER_ID, "   "))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.createFromTemplate(USER_ID, null))
                .isInstanceOf(BadRequestException.class);

        verify(studyPlanRepository, never()).saveAndFlush(any());
        verify(subjectRepository, never()).saveAllAndFlush(anyList());
        verify(topicRepository, never()).saveAllAndFlush(anyList());
    }
}
