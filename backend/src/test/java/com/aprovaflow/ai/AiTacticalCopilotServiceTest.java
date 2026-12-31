package com.aprovaflow.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.dashboard.AnalyticsRange;
import com.aprovaflow.dashboard.AnalyticsService;
import com.aprovaflow.mockexam.MockExam;
import com.aprovaflow.mockexam.MockExamRepository;
import com.aprovaflow.mockexam.MockExamScoringMode;
import com.aprovaflow.mockexam.MockExamService;
import com.aprovaflow.plan.StudyPlan;
import com.aprovaflow.plan.StudyPlanRepository;
import com.aprovaflow.study.FatigueLevel;
import com.aprovaflow.study.FatigueThermometerService;
import com.aprovaflow.study.ReviewQueryService;
import com.aprovaflow.study.ReviewScheduleRepository;
import com.aprovaflow.study.ReviewStatus;
import com.aprovaflow.study.ReviewTopicRow;
import com.aprovaflow.study.SessionAnalyticsRow;
import com.aprovaflow.study.StudySessionRepository;
import com.aprovaflow.user.PlanLimitsPolicy;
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
class AiTacticalCopilotServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T19:00:00Z");
    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private UserRepository userRepository;
    private AiUsageLogRepository usageLogRepository;
    private StudySessionRepository studySessionRepository;
    private ReviewScheduleRepository reviewScheduleRepository;
    private StudyPlanRepository studyPlanRepository;
    private MockExamRepository mockExamRepository;
    private StubAiClient aiClient;
    private AiTacticalCopilotService service;
    private Map<UUID, User> users;
    private List<AiUsageLog> logs;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        users = new HashMap<>();
        logs = new ArrayList<>();
        userRepository = mock(UserRepository.class);
        usageLogRepository = mock(AiUsageLogRepository.class);
        studySessionRepository = mock(StudySessionRepository.class);
        reviewScheduleRepository = mock(ReviewScheduleRepository.class);
        studyPlanRepository = mock(StudyPlanRepository.class);
        mockExamRepository = mock(MockExamRepository.class);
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

        when(studySessionRepository.findAnalyticsRowsByUserIdAndFinishedAtBetween(any(), any(), any()))
                .thenReturn(List.of());
        when(reviewScheduleRepository.findReviewRowsByUserId(any())).thenReturn(List.of());
        when(studyPlanRepository.findByUserIdAndActiveTrue(any())).thenReturn(Optional.empty());
        when(studyPlanRepository.findAllByUserIdOrderByActiveDescCreatedAtDescIdDesc(any()))
                .thenReturn(List.of());
        when(mockExamRepository.findAllByUserIdAndPlanIdOrderByTakenOnAscCreatedAtAscIdAsc(any(), any()))
                .thenReturn(List.of());

        PlanLimitsPolicy planLimitsPolicy = new PlanLimitsPolicy(userRepository, clock);
        AnalyticsService analyticsService = new AnalyticsService(
                studySessionRepository,
                planLimitsPolicy,
                new FatigueThermometerService(),
                clock);
        ReviewQueryService reviewQueryService = new ReviewQueryService(reviewScheduleRepository, clock);
        MockExamService mockExamService = new MockExamService(
                mockExamRepository,
                studyPlanRepository,
                clock);

        AiProperties properties = AiTestFixtures.defaultProperties(true, "secret-key");
        AiGatewayService gatewayService = new AiGatewayService(
                new AiQuotaReservationService(userRepository, usageLogRepository, properties, clock),
                aiClient,
                properties);

        service = new AiTacticalCopilotService(
                analyticsService,
                reviewQueryService,
                studyPlanRepository,
                mockExamService,
                gatewayService,
                new ObjectMapper());
    }

    @Test
    void blocksEmptyStudyPeriodAndBlockedProRangeBeforeCallingProvider() {
        User freeStudent = createStudent(PlanType.FREE, true);

        // 0 sessões no período -> 422 sem acionar IA
        assertThatThrownBy(() -> service.generatePlan(freeStudent.getId(), "week"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("sessão");

        // Free solicitando range estendido (month) -> 422 sem acionar IA
        assertThatThrownBy(() -> service.generatePlan(freeStudent.getId(), "month"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");

        assertThat(aiClient.invocations).isZero();
        assertThat(logs).isEmpty();
    }

    @Test
    void crossesMetricsReviewsFatigueAndMockExamAndPreservesQuotaOnMalformedAiOutput() {
        User proStudent = createStudent(PlanType.PRO, true);
        UUID penalId = UUID.randomUUID();
        UUID portId = UUID.randomUUID();

        // Sessão 1 (< 60 min) forma o baseline de 90%; Sessão 2 atinge 60 min contínuos com 40% -> HIGH_FATIGUE
        Instant block1Start = Instant.parse("2026-12-29T13:00:00Z");
        Instant block1End = Instant.parse("2026-12-29T13:30:00Z");
        Instant block2Start = Instant.parse("2026-12-29T13:35:00Z");
        Instant block2End = Instant.parse("2026-12-29T14:05:00Z");

        when(studySessionRepository.findAnalyticsRowsByUserIdAndFinishedAtBetween(any(), any(), any()))
                .thenReturn(List.of(
                        new SessionAnalyticsRow(
                                portId,
                                "Língua Portuguesa",
                                "#2563EB",
                                1800,
                                20,
                                18,
                                block1Start,
                                block1End),
                        new SessionAnalyticsRow(
                                penalId,
                                "Direito Penal",
                                "#DC2626",
                                1800,
                                20,
                                8,
                                block2Start,
                                block2End)));

        when(reviewScheduleRepository.findReviewRowsByUserId(proStudent.getId()))
                .thenReturn(List.of(
                        new ReviewTopicRow(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                "Teoria do Crime",
                                null,
                                penalId,
                                "Direito Penal",
                                "#DC2626",
                                UUID.randomUUID(),
                                "PF Agente",
                                new BigDecimal("40.00"),
                                ReviewStatus.CRITICAL,
                                block2End,
                                LocalDate.of(2026, 12, 30),
                                20L,
                                8L)));

        StudyPlan activePlan = StudyPlan.create(
                proStudent.getId(),
                "PF Agente",
                null,
                LocalDate.of(2027, 2, 13),
                true,
                NOW);
        when(studyPlanRepository.findByUserIdAndActiveTrue(proStudent.getId()))
                .thenReturn(Optional.of(activePlan));
        when(studyPlanRepository.findByIdAndUserId(activePlan.getId(), proStudent.getId()))
                .thenReturn(Optional.of(activePlan));
        when(mockExamRepository.findAllByUserIdAndPlanIdOrderByTakenOnAscCreatedAtAscIdAsc(
                proStudent.getId(), activePlan.getId()))
                .thenReturn(List.of(MockExam.record(
                        proStudent.getId(),
                        new MockExam.Spec(
                                activePlan.getId(),
                                "Simulado Nacional 01",
                                LocalDate.of(2026, 12, 27),
                                MockExamScoringMode.CEBRASPE,
                                BigDecimal.ONE,
                                100,
                                75,
                                15,
                                10,
                                240,
                                null),
                        NOW)));

        // 1. JSON vazio falha sem consumir cota
        aiClient.setNextResponse("{\"headline\":\"Sem ações\",\"priorities\":[],\"weeklyActions\":[]}");
        assertThatThrownBy(() -> service.generatePlan(proStudent.getId(), "week"))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(logs).singleElement().satisfies(l -> assertThat(l.getStatus()).isEqualTo(AiUsageStatus.FAILED));

        // 2. JSON válido gera plano tático completo cruzando todas as fontes
        aiClient.setNextResponse("""
                {
                  "headline": "Priorize Direito Penal em blocos curtos nesta semana",
                  "summary": "Sua média geral caiu após 60 minutos contínuos e Direito Penal concentra o principal gargalo.",
                  "priorities": [
                    {
                      "subjectName": "Direito Penal",
                      "action": "Reforçar Teoria do Crime com baterias de 20 questões",
                      "reason": "Taxa de 40% e tópico crítico vencido hoje",
                      "suggestedHoursPercentage": 45
                    },
                    {
                      "subjectName": "Língua Portuguesa",
                      "action": "Manter manutenção com revisões curtas",
                      "reason": "Desempenho sólido de 90%",
                      "suggestedHoursPercentage": 25
                    }
                  ],
                  "weeklyActions": [
                    "Inserir pausa de 15 min antes de completar 60 min contínuos.",
                    "Revisar Teoria do Crime no início da sessão enquanto a atenção está no pico.",
                    "Usar o próximo simulado para aferir evolução em Penal."
                  ],
                  "fatigueGuidance": "Queda de 50 p.p. detectada após 60 min contínuos; ative Pomodoro 50/10."
                }
                """);

        TacticalPlanResponse plan = service.generatePlan(proStudent.getId(), "week");

        assertThat(plan.modelTier()).isEqualTo(AiModelTier.STANDARD);
        assertThat(plan.modelName()).isEqualTo("gemini-3.8-flash");
        assertThat(plan.range()).isEqualTo(AnalyticsRange.WEEK);
        assertThat(plan.headline()).contains("Direito Penal");
        assertThat(plan.priorities()).hasSize(2);
        assertThat(plan.weeklyActions()).hasSize(3);
        assertThat(plan.metricsSnapshot().totalHours()).isEqualByComparingTo("1.00");
        assertThat(plan.metricsSnapshot().averageQuestionsPerHour()).isEqualByComparingTo("40.00");
        assertThat(plan.metricsSnapshot().criticalTopicsCount()).isEqualTo(1);
        assertThat(plan.metricsSnapshot().dueReviewsCount()).isEqualTo(1);
        assertThat(plan.metricsSnapshot().fatigueLevel()).isEqualTo(FatigueLevel.HIGH_FATIGUE);
        assertThat(plan.metricsSnapshot().activePlanName()).isEqualTo("PF Agente");
        assertThat(plan.metricsSnapshot().daysUntilExam()).isEqualTo(45L);
        assertThat(plan.metricsSnapshot().latestMockExamNetPercentage()).isEqualByComparingTo("60.00");

        assertThat(aiClient.lastPrompt)
                .contains("Direito Penal")
                .contains("Língua Portuguesa")
                .contains("Teoria do Crime")
                .contains("HIGH_FATIGUE")
                .contains("PF Agente")
                .contains("60.00");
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
            return new AiGenerationResult(nextResponse.get(), 320, 140, 460);
        }
    }
}
