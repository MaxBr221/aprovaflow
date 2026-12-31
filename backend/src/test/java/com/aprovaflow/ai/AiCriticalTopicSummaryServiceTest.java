package com.aprovaflow.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.plan.Topic;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.study.ReviewScheduleRepository;
import com.aprovaflow.study.ReviewStatus;
import com.aprovaflow.study.ReviewTopicRow;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
class AiCriticalTopicSummaryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T19:00:00Z");
    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private UserRepository userRepository;
    private AiUsageLogRepository usageLogRepository;
    private TopicRepository topicRepository;
    private ReviewScheduleRepository reviewScheduleRepository;
    private StubAiClient aiClient;
    private AiCriticalTopicSummaryService service;
    private Map<UUID, User> users;
    private List<AiUsageLog> logs;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        users = new HashMap<>();
        logs = new ArrayList<>();
        userRepository = mock(UserRepository.class);
        usageLogRepository = mock(AiUsageLogRepository.class);
        topicRepository = mock(TopicRepository.class);
        reviewScheduleRepository = mock(ReviewScheduleRepository.class);
        aiClient = new StubAiClient();

        when(userRepository.findById(any()))
                .thenAnswer(inv -> Optional.ofNullable(users.get(inv.getArgument(0))));
        when(userRepository.findByIdForUpdate(any()))
                .thenAnswer(inv -> Optional.ofNullable(users.get(inv.getArgument(0))));
        when(usageLogRepository.saveAndFlush(any(AiUsageLog.class))).thenAnswer(inv -> {
            AiUsageLog log = inv.getArgument(0);
            if (log.getId() == null) {
                ReflectionTestUtils.setField(log, "id", UUID.randomUUID());
            }
            logs.removeIf(existing -> existing.getId().equals(log.getId()));
            logs.add(log);
            return log;
        });
        when(usageLogRepository.findById(any())).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            return logs.stream().filter(l -> l.getId().equals(id)).findFirst();
        });
        when(usageLogRepository.countActiveUsage(any(), anyString(), any(), any())).thenAnswer(inv -> {
            UUID userId = inv.getArgument(0);
            String month = inv.getArgument(1);
            AiOperation op = inv.getArgument(2);
            return logs.stream()
                    .filter(l -> l.getUserId().equals(userId))
                    .filter(l -> l.getUsageMonth().equals(month))
                    .filter(l -> l.getOperation() == op)
                    .filter(l -> l.getStatus() == AiUsageStatus.COMPLETED || l.getStatus() == AiUsageStatus.PENDING)
                    .count();
        });

        AiProperties properties = AiTestFixtures.defaultProperties(true, "secret-key");
        AiGatewayService gateway = new AiGatewayService(
                new AiQuotaReservationService(userRepository, usageLogRepository, properties, clock),
                aiClient,
                properties);

        service = new AiCriticalTopicSummaryService(
                topicRepository,
                reviewScheduleRepository,
                gateway,
                new ObjectMapper(),
                clock);
    }

    @Test
    void returns404WhenTopicIsNotOwnedOrMissingWithoutTouchingProvider() {
        User student = createStudent(PlanType.FREE, true);
        UUID missingTopicId = UUID.randomUUID();
        when(topicRepository.findByIdAndUserId(missingTopicId, student.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.summarize(student.getId(), missingTopicId))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThat(aiClient.invocations).isZero();
        assertThat(logs).isEmpty();
    }

    @Test
    void rejects422WhenTopicIsNotCriticalWithoutConsumingQuota() {
        User student = createStudent(PlanType.FREE, true);
        UUID subjectId = UUID.randomUUID();
        Topic ownedTopic = Topic.create(subjectId, student.getId(), "Atos Administrativos", null, 0, NOW);

        when(topicRepository.findByIdAndUserId(ownedTopic.getId(), student.getId()))
                .thenReturn(Optional.of(ownedTopic));
        when(reviewScheduleRepository.findReviewRowByUserIdAndTopicId(student.getId(), ownedTopic.getId()))
                .thenReturn(Optional.of(new ReviewTopicRow(
                        UUID.randomUUID(),
                        ownedTopic.getId(),
                        ownedTopic.getName(),
                        null,
                        subjectId,
                        "Direito Administrativo",
                        "#0EA5E9",
                        UUID.randomUUID(),
                        "PF Agente",
                        new BigDecimal("72.50"),
                        ReviewStatus.ATTENTION,
                        NOW.minusSeconds(3600),
                        LocalDate.of(2027, 1, 5),
                        40L,
                        29L)));

        assertThatThrownBy(() -> service.summarize(student.getId(), ownedTopic.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Crítico");

        assertThat(aiClient.invocations).isZero();
        assertThat(logs).isEmpty();
    }

    @Test
    void generatesChecklistForCriticalTopicAndPreservesQuotaOnMalformedOutput() {
        User freeStudent = createStudent(PlanType.FREE, true);
        UUID subjectId = UUID.randomUUID();
        Topic criticalTopic = Topic.create(subjectId, freeStudent.getId(), "Teoria do Crime", null, 0, NOW);

        when(topicRepository.findByIdAndUserId(criticalTopic.getId(), freeStudent.getId()))
                .thenReturn(Optional.of(criticalTopic));
        when(reviewScheduleRepository.findReviewRowByUserIdAndTopicId(freeStudent.getId(), criticalTopic.getId()))
                .thenReturn(Optional.of(new ReviewTopicRow(
                        UUID.randomUUID(),
                        criticalTopic.getId(),
                        criticalTopic.getName(),
                        null,
                        subjectId,
                        "Direito Penal",
                        "#DC2626",
                        UUID.randomUUID(),
                        "Polícia Federal",
                        new BigDecimal("45.00"),
                        ReviewStatus.CRITICAL,
                        NOW.minusSeconds(86400),
                        LocalDate.of(2026, 12, 29),
                        20L,
                        9L)));

        // 1. Retorno malformado/vazio não pode queimar cota
        aiClient.setNextResponse("{\"diagnosis\":\"vazio\",\"reviewChecklist\":[]}");
        assertThatThrownBy(() -> service.summarize(freeStudent.getId(), criticalTopic.getId()))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(logs).singleElement().satisfies(l -> assertThat(l.getStatus()).isEqualTo(AiUsageStatus.FAILED));

        // 2. Retorno válido gera resumo e checklist usando modelo econômico no plano Free
        aiClient.setNextResponse("""
                {
                  "diagnosis": "Desempenho de 45% indica confusão entre excludentes de ilicitude e culpabilidade.",
                  "reviewChecklist": [
                    "Revisar Art. 23 a 25 do CP (legítima defesa e estado de necessidade).",
                    "Diferenciar erro de tipo essencial do erro de proibição.",
                    "Resolver bateria curta focada em dolo eventual vs culpa consciente."
                  ],
                  "memoryTraps": [
                    "Excesso punível aplica-se em todas as excludentes de ilicitude.",
                    "Coação física irresistível exclui conduta (fato típico), não culpabilidade."
                  ],
                  "practiceFocus": "Resolver 15 questões comentadas separando tipicidade, ilicitude e culpabilidade."
                }
                """);

        CriticalTopicSummaryResponse response =
                service.summarize(freeStudent.getId(), criticalTopic.getId());

        assertThat(response.modelTier()).isEqualTo(AiModelTier.ECONOMIC);
        assertThat(response.modelName()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(response.topicId()).isEqualTo(criticalTopic.getId());
        assertThat(response.topicName()).isEqualTo("Teoria do Crime");
        assertThat(response.subjectName()).isEqualTo("Direito Penal");
        assertThat(response.accuracyRate()).isEqualByComparingTo("45.00");
        assertThat(response.totalQuestionsAttempted()).isEqualTo(20L);
        assertThat(response.diagnosis()).contains("excludentes de ilicitude");
        assertThat(response.reviewChecklist()).hasSize(3);
        assertThat(response.memoryTraps()).hasSize(2);
        assertThat(response.practiceFocus()).contains("15 questões");
        assertThat(aiClient.lastPrompt).contains("Teoria do Crime").contains("Direito Penal").contains("45.00");
    }

    private User createStudent(PlanType planType, boolean emailVerified) {
        User user = User.createLocal("Estudante", UUID.randomUUID() + "@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        if (planType == PlanType.PRO) {
            user.updatePlanType(PlanType.PRO, NOW);
        }
        if (emailVerified) {
            user.markEmailVerified(NOW);
        }
        users.put(user.getId(), user);
        return user;
    }

    private static final class StubAiClient implements AiClient {
        private int invocations;
        private String lastPrompt = "";
        private final AtomicReference<String> nextResponse = new AtomicReference<>("{}");

        void setNextResponse(String json) {
            nextResponse.set(json);
        }

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public AiGenerationResult generate(String modelName, AiGenerationRequest request) {
            invocations++;
            lastPrompt = request.prompt();
            return new AiGenerationResult(nextResponse.get(), 210, 95, 305);
        }
    }
}
