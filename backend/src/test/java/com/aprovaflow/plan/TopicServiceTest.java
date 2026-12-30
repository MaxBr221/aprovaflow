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
class TopicServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T15:45:00Z");
    private static final UUID STUDENT_A = UUID.randomUUID();
    private static final UUID STUDENT_B = UUID.randomUUID();

    private final Map<UUID, Subject> subjectsStore = new LinkedHashMap<>();
    private final Map<UUID, Topic> topicsStore = new LinkedHashMap<>();

    private final SubjectRepository subjectRepository = mock(SubjectRepository.class);
    private final TopicRepository topicRepository = mock(TopicRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private TopicService service;
    private Subject subjectA1;
    private Subject subjectA2;
    private Subject subjectB1;

    @BeforeEach
    void setUp() {
        subjectsStore.clear();
        topicsStore.clear();

        when(subjectRepository.findByIdAndUserId(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID subjectId = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return Optional.ofNullable(subjectsStore.get(subjectId))
                            .filter(subject -> subject.getUserId().equals(userId));
                });

        when(topicRepository.saveAndFlush(any(Topic.class))).thenAnswer(inv -> {
            Topic topic = inv.getArgument(0);
            topicsStore.put(topic.getId(), topic);
            return topic;
        });
        when(topicRepository.saveAllAndFlush(any())).thenAnswer(inv -> {
            List<Topic> list = inv.getArgument(0);
            for (Topic t : list) {
                topicsStore.put(t.getId(), t);
            }
            return list;
        });
        doAnswer(inv -> {
            Topic topic = inv.getArgument(0);
            topicsStore.remove(topic.getId());
            return null;
        }).when(topicRepository).delete(any(Topic.class));
        when(topicRepository.findByIdAndSubjectIdAndUserId(any(UUID.class), any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID topicId = inv.getArgument(0);
                    UUID subjectId = inv.getArgument(1);
                    UUID userId = inv.getArgument(2);
                    return Optional.ofNullable(topicsStore.get(topicId))
                            .filter(t -> t.getSubjectId().equals(subjectId) && t.getUserId().equals(userId));
                });
        when(topicRepository.findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID subjectId = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return topicsStore.values().stream()
                            .filter(t -> t.getSubjectId().equals(subjectId) && t.getUserId().equals(userId))
                            .sorted(Comparator.comparingInt(Topic::getSortOrder)
                                    .thenComparing(Topic::getId))
                            .toList();
                });

        UUID planA = UUID.randomUUID();
        UUID planB = UUID.randomUUID();
        subjectA1 = saveSubject(Subject.create(planA, STUDENT_A, "Direito Penal", "#DC2626", 3, 0, NOW.minusSeconds(60)));
        subjectA2 = saveSubject(Subject.create(planA, STUDENT_A, "Informática", "#10B981", 2, 1, NOW.minusSeconds(40)));
        subjectB1 = saveSubject(Subject.create(planB, STUDENT_B, "Português", "#2563EB", 3, 0, NOW.minusSeconds(30)));

        service = new TopicService(subjectRepository, topicRepository, clock);
    }

    @Test
    void createsIndividualAndBulkTopicsAppendingSortOrderAndEnforcesSubjectAndStudentIsolation() {
        TopicResponse first = service.create(
                STUDENT_A,
                subjectA1.getId(),
                new SaveTopicRequest(
                        "  Aplicação da Lei Penal  ",
                        "  https://www.tecconcursos.com.br/s/Q100  "));

        assertThat(first.subjectId()).isEqualTo(subjectA1.getId());
        assertThat(first.name()).isEqualTo("Aplicação da Lei Penal");
        assertThat(first.externalQuestionsUrl()).isEqualTo("https://www.tecconcursos.com.br/s/Q100");
        assertThat(first.completed()).isFalse();
        assertThat(first.sortOrder()).isZero();

        List<TopicResponse> bulk = service.createBulk(
                STUDENT_A,
                subjectA1.getId(),
                new BulkCreateTopicsRequest("""
                        
                          Teoria do Crime  \r
                        
                        Excludentes de Ilicitude
                          \t  
                        Crimes contra a Administração Pública
                        """));

        assertThat(bulk).hasSize(3);
        assertThat(bulk).extracting(TopicResponse::name).containsExactly(
                "Teoria do Crime",
                "Excludentes de Ilicitude",
                "Crimes contra a Administração Pública");
        assertThat(bulk).extracting(TopicResponse::sortOrder).containsExactly(1, 2, 3);
        assertThat(bulk).allMatch(t -> !t.completed() && t.externalQuestionsUrl() == null);

        List<TopicResponse> listed = service.list(STUDENT_A, subjectA1.getId());
        assertThat(listed).hasSize(4);
        assertThat(listed).extracting(TopicResponse::sortOrder).containsExactly(0, 1, 2, 3);

        TopicResponse fetched = service.getById(STUDENT_A, subjectA1.getId(), first.id());
        assertThat(fetched).isEqualTo(first);

        // Bulk inválido: apenas linhas vazias ou linha > 300 chars -> 422 atômico (nenhum tópico extra salvo)
        assertThatThrownBy(() -> service.createBulk(
                STUDENT_A, subjectA1.getId(), new BulkCreateTopicsRequest("   \n\r\n\t  ")))
                .isInstanceOf(BusinessRuleException.class);
        String overLimitLine = "A".repeat(Topic.MAX_NAME_LENGTH + 1);
        assertThatThrownBy(() -> service.createBulk(
                STUDENT_A, subjectA1.getId(), new BulkCreateTopicsRequest("Linha válida\n" + overLimitLine)))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(service.list(STUDENT_A, subjectA1.getId())).hasSize(4);

        // Cross-subject da mesma estudante e cross-student retornam 404 anti-enumeração
        assertThatThrownBy(() -> service.getById(STUDENT_A, subjectA2.getId(), first.id()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.list(STUDENT_B, subjectA1.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.create(
                STUDENT_B, subjectA1.getId(), new SaveTopicRequest("Invasão", null)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.createBulk(
                STUDENT_B, subjectA1.getId(), new BulkCreateTopicsRequest("Invasão")))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getById(STUDENT_B, subjectB1.getId(), first.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updatesDetailsTogglesCompletionAndCompactsSortOrderOnDelete() {
        TopicResponse t0 = service.create(
                STUDENT_A, subjectA1.getId(), new SaveTopicRequest("Inquérito Policial", null));
        TopicResponse t1 = service.create(
                STUDENT_A, subjectA1.getId(), new SaveTopicRequest("Ação Penal", "https://www.qconcursos.com/q/1"));
        TopicResponse t2 = service.create(
                STUDENT_A, subjectA1.getId(), new SaveTopicRequest("Prisões", null));

        // 1. Toggle completion alterna true -> false
        TopicResponse completed = service.toggleComplete(STUDENT_A, subjectA1.getId(), t1.id());
        assertThat(completed.completed()).isTrue();
        assertThat(completed.sortOrder()).isEqualTo(1);

        // 2. PUT atualiza nome/URL preservando completed=true e sortOrder=1
        TopicResponse updated = service.update(
                STUDENT_A,
                subjectA1.getId(),
                t1.id(),
                new SaveTopicRequest(
                        "  Ação Penal Pública e Privada  ",
                        "  https://www.tecconcursos.com.br/s/Q999  "));
        assertThat(updated.name()).isEqualTo("Ação Penal Pública e Privada");
        assertThat(updated.externalQuestionsUrl()).isEqualTo("https://www.tecconcursos.com.br/s/Q999");
        assertThat(updated.completed()).isTrue();
        assertThat(updated.sortOrder()).isEqualTo(1);

        // Limpar URL passando branco e destravar toggle para false
        TopicResponse cleared = service.update(
                STUDENT_A, subjectA1.getId(), t1.id(), new SaveTopicRequest("Ação Penal", "   "));
        assertThat(cleared.externalQuestionsUrl()).isNull();

        TopicResponse uncompleted = service.toggleComplete(STUDENT_A, subjectA1.getId(), t1.id());
        assertThat(uncompleted.completed()).isFalse();

        // 3. DELETE do item do meio compacta [t0, t2] para sortOrder [0, 1] e próximo entra em 2
        service.delete(STUDENT_A, subjectA1.getId(), t1.id());

        List<TopicResponse> afterDelete = service.list(STUDENT_A, subjectA1.getId());
        assertThat(afterDelete).extracting(TopicResponse::id).containsExactly(t0.id(), t2.id());
        assertThat(afterDelete).extracting(TopicResponse::sortOrder).containsExactly(0, 1);

        TopicResponse t3 = service.create(
                STUDENT_A, subjectA1.getId(), new SaveTopicRequest("Provas", null));
        assertThat(t3.sortOrder()).isEqualTo(2);

        // Cross-subject e cross-student retornam 404 sem mutar estado
        assertThatThrownBy(() -> service.update(
                STUDENT_A, subjectA2.getId(), t0.id(), new SaveTopicRequest("X", null)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.toggleComplete(STUDENT_A, subjectA2.getId(), t0.id()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(STUDENT_A, subjectA2.getId(), t0.id()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(STUDENT_B, subjectA1.getId(), t0.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private Subject saveSubject(Subject subject) {
        subjectsStore.put(subject.getId(), subject);
        return subject;
    }
}
