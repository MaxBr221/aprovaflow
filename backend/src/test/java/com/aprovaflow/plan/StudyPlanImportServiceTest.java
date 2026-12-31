package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.user.PlanLimitsPolicy;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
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
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
class StudyPlanImportServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T16:10:00Z");
    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private StudyPlanRepository studyPlanRepository;
    private SubjectRepository subjectRepository;
    private TopicRepository topicRepository;
    private UserRepository userRepository;
    private StudyPlanImportService service;

    @BeforeEach
    void setUp() {
        studyPlanRepository = mock(StudyPlanRepository.class);
        subjectRepository = mock(SubjectRepository.class);
        topicRepository = mock(TopicRepository.class);
        userRepository = mock(UserRepository.class);

        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new StudyPlanImportService(
                studyPlanRepository,
                subjectRepository,
                topicRepository,
                new PlanLimitsPolicy(userRepository, clock),
                clock);
    }

    @Test
    void importsReviewedDraftAtomicallyDeactivatingPreviousPlanWhenRequested() {
        User proUser = User.createLocal("Carlos", "carlos@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(proUser, "id", UUID.randomUUID());
        proUser.updatePlanType(PlanType.PRO, NOW);

        StudyPlan existingActive = StudyPlan.create(
                proUser.getId(), "Edital Antigo", null, null, true, NOW.minusSeconds(120));

        when(userRepository.findById(proUser.getId())).thenReturn(Optional.of(proUser));
        when(studyPlanRepository.countByUserId(proUser.getId())).thenReturn(1L);
        when(studyPlanRepository.findByUserIdAndActiveTrue(proUser.getId()))
                .thenReturn(Optional.of(existingActive));
        when(studyPlanRepository.saveAndFlush(any(StudyPlan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(subjectRepository.saveAllAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(topicRepository.saveAllAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        ImportStudyPlanRequest request = new ImportStudyPlanRequest(
                "TRT — Analista Judiciário",
                "Rascunho conferido",
                LocalDate.of(2027, 5, 10),
                true,
                List.of(
                        new ImportStudyPlanRequest.ImportSubjectItem(
                                "Língua Portuguesa",
                                "#2563EB",
                                3,
                                List.of(
                                        new ImportStudyPlanRequest.ImportTopicItem("Interpretação", null),
                                        new ImportStudyPlanRequest.ImportTopicItem("Sintaxe", "https://tecconcursos.com.br/q/1"))),
                        new ImportStudyPlanRequest.ImportSubjectItem(
                                "Direito Constitucional",
                                "#7C3AED",
                                2,
                                List.of(new ImportStudyPlanRequest.ImportTopicItem("Direitos Fundamentais", null)))));

        ImportedStudyPlanResponse response = service.importDraft(proUser.getId(), request);

        assertThat(existingActive.isActive()).isFalse();
        assertThat(response.plan().name()).isEqualTo("TRT — Analista Judiciário");
        assertThat(response.plan().active()).isTrue();
        assertThat(response.plan().examDate()).isEqualTo(LocalDate.of(2027, 5, 10));
        assertThat(response.subjectsCount()).isEqualTo(2);
        assertThat(response.topicsCount()).isEqualTo(3);

        verify(subjectRepository).saveAllAndFlush(any());
        verify(topicRepository).saveAllAndFlush(any());
    }

    @Test
    void rejectsImportWhenFreeUserAlreadyHasMaxPlans() {
        User freeUser = User.createLocal("Joana", "joana@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(freeUser, "id", UUID.randomUUID());

        when(userRepository.findById(freeUser.getId())).thenReturn(Optional.of(freeUser));
        when(studyPlanRepository.countByUserId(freeUser.getId())).thenReturn(1L);

        ImportStudyPlanRequest request = new ImportStudyPlanRequest(
                "Segundo Edital",
                null,
                null,
                false,
                List.of(new ImportStudyPlanRequest.ImportSubjectItem(
                        "Informática",
                        "#10B981",
                        2,
                        List.of(new ImportStudyPlanRequest.ImportTopicItem("Redes", null)))));

        assertThatThrownBy(() -> service.importDraft(freeUser.getId(), request))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("plano Free permite até 1 edital");

        verify(studyPlanRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsDuplicateSubjectsOrTopicsDuringDraftImport() {
        User proUser = User.createLocal("Carlos", "carlos-dup@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(proUser, "id", UUID.randomUUID());
        proUser.updatePlanType(PlanType.PRO, NOW);

        when(userRepository.findById(proUser.getId())).thenReturn(Optional.of(proUser));
        when(studyPlanRepository.countByUserId(proUser.getId())).thenReturn(0L);

        ImportStudyPlanRequest duplicateSubjects = new ImportStudyPlanRequest(
                "Edital Duplicado",
                null,
                null,
                true,
                List.of(
                        new ImportStudyPlanRequest.ImportSubjectItem(
                                "Língua Portuguesa",
                                "#2563EB",
                                2,
                                List.of(new ImportStudyPlanRequest.ImportTopicItem("Crase", null))),
                        new ImportStudyPlanRequest.ImportSubjectItem(
                                "lingua portuguesa",
                                "#7C3AED",
                                3,
                                List.of(new ImportStudyPlanRequest.ImportTopicItem("Sintaxe", null)))));

        assertThatThrownBy(() -> service.importDraft(proUser.getId(), duplicateSubjects))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Matéria duplicada");

        ImportStudyPlanRequest duplicateTopics = new ImportStudyPlanRequest(
                "Tópicos Duplicados",
                null,
                null,
                true,
                List.of(new ImportStudyPlanRequest.ImportSubjectItem(
                        "Direito Penal",
                        "#DC2626",
                        3,
                        List.of(
                                new ImportStudyPlanRequest.ImportTopicItem("Teoria do Crime", null),
                                new ImportStudyPlanRequest.ImportTopicItem("TEORIA DO CRIME", null)))));

        assertThatThrownBy(() -> service.importDraft(proUser.getId(), duplicateTopics))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Tópico duplicado");

        verify(studyPlanRepository, never()).saveAndFlush(any());
    }
}
