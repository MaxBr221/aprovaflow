package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.ai.AiClient;
import com.aprovaflow.ai.AiGenerationRequest;
import com.aprovaflow.ai.AiGenerationResult;
import com.aprovaflow.ai.AiModelTier;
import com.aprovaflow.ai.AiOperation;
import com.aprovaflow.ai.AiProperties;
import com.aprovaflow.ai.AiQuotaReservationService;
import com.aprovaflow.ai.AiUsageLog;
import com.aprovaflow.ai.AiUsageLogRepository;
import com.aprovaflow.ai.AiUsageStatus;
import com.aprovaflow.ai.AiGatewayService;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ServiceUnavailableException;
import com.aprovaflow.user.PlanLimitsPolicy;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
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
class StudyPlanAiExtractorServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T16:00:00Z");
    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";
    private static final String VALID_EDITAL_TEXT = """
            CONTEUDO PROGRAMATICO - CONCURSO AGENTE ADMINISTRATIVO
            1. LINGUA PORTUGUESA: Compreensao e interpretacao de textos; Ortografia oficial; Acentuacao grafica; Crase.
            2. DIREITO ADMINISTRATIVO: Principios administrativos; Atos administrativos; Lei 14.133/2021.
            3. INFORMATICA: Seguranca da informacao, sistemas operacionais e redes de computadores.
            """;

    private UserRepository userRepository;
    private AiUsageLogRepository usageLogRepository;
    private StudyPlanRepository studyPlanRepository;
    private StubAiClient aiClient;
    private StudyPlanAiExtractorService service;
    private Map<UUID, User> users;
    private List<AiUsageLog> logs;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        users = new HashMap<>();
        logs = new ArrayList<>();
        userRepository = mock(UserRepository.class);
        usageLogRepository = mock(AiUsageLogRepository.class);
        studyPlanRepository = mock(StudyPlanRepository.class);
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

        AiProperties aiProperties = new AiProperties(
                true,
                "secret-test-key",
                "https://generativelanguage.googleapis.com",
                "2026-05-20",
                "gemini-3.5-flash-lite",
                "gemini-3.8-flash",
                "",
                Duration.ofSeconds(60),
                Duration.ofMinutes(3),
                1,
                3,
                20,
                60);

        AiQuotaReservationService reservationService =
                new AiQuotaReservationService(userRepository, usageLogRepository, aiProperties, clock);
        AiGatewayService gatewayService = new AiGatewayService(reservationService, aiClient, aiProperties);
        PlanLimitsPolicy planLimitsPolicy = new PlanLimitsPolicy(userRepository, clock);

        service = new StudyPlanAiExtractorService(
                studyPlanRepository,
                planLimitsPolicy,
                gatewayService,
                new PdfEditalTextExtractor(),
                new ObjectMapper());
    }

    @Test
    void blocksFreeUserWhoReachedPlanLimitAndInvalidTextBeforeCallingAi() {
        User freeUserWithPlan = createStudent(PlanType.FREE, true);
        when(studyPlanRepository.countByUserId(freeUserWithPlan.getId())).thenReturn(1L);

        assertThatThrownBy(() -> service.extractFromText(freeUserWithPlan.getId(), VALID_EDITAL_TEXT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("plano Free permite até 1 edital");

        User freeUserEmpty = createStudent(PlanType.FREE, true);
        when(studyPlanRepository.countByUserId(freeUserEmpty.getId())).thenReturn(0L);

        assertThatThrownBy(() -> service.extractFromText(freeUserEmpty.getId(), "texto curto demais"))
                .isInstanceOf(BusinessRuleException.class);

        String oversized = "a".repeat(120_001);
        assertThatThrownBy(() -> service.extractFromText(freeUserEmpty.getId(), oversized))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("120.000");

        assertThat(aiClient.invocations).isZero();
        assertThat(logs).isEmpty();
    }

    @Test
    void extractsNormalizesDeduplicatesClampsWeightsAndDoesNotPersistEntities() {
        User freeStudent = createStudent(PlanType.FREE, true);
        when(studyPlanRepository.countByUserId(freeStudent.getId())).thenReturn(0L);

        String longTopic = "Tópico muito extenso ".repeat(20);
        aiClient.setNextResponseJson("""
                {
                  "suggestedPlanName": "  Edital Polícia Federal — Agente 2027  ",
                  "suggestedDescription": "Extrato automatizado de matérias nucleares.",
                  "suggestedExamDate": "2027-04-18",
                  "subjects": [
                    {
                      "name": "Língua Portuguesa",
                      "suggestedWeight": 5,
                      "topics": [
                        "Compreensão de Textos",
                        "   ",
                        "Crase",
                        "CRASE",
                        "%s"
                      ]
                    },
                    {
                      "name": "lingua  portuguesa",
                      "suggestedWeight": 0,
                      "topics": ["Pontuação"]
                    },
                    {
                      "name": "Direito Administrativo",
                      "suggestedWeight": 2,
                      "topics": ["Atos Administrativos", "Licitações (Lei 14.133/2021)"]
                    }
                  ]
                }
                """.formatted(longTopic));

        ExtractedStudyPlanResponse draft = service.extractFromText(freeStudent.getId(), VALID_EDITAL_TEXT);

        assertThat(draft.modelTier()).isEqualTo(AiModelTier.ECONOMIC);
        assertThat(draft.modelName()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(draft.sourceType()).isEqualTo(EditalExtractionSourceType.TEXT);
        assertThat(draft.suggestedPlanName()).isEqualTo("Edital Polícia Federal — Agente 2027");
        assertThat(draft.suggestedDescription()).isEqualTo("Extrato automatizado de matérias nucleares.");
        assertThat(draft.suggestedExamDate()).isEqualTo(LocalDate.of(2027, 4, 18));

        // Duas ocorrências da mesma matéria são mescladas mantendo ordem, maior peso limitado em 3 e tópicos únicos
        assertThat(draft.subjects()).hasSize(2);
        ExtractedStudyPlanResponse.ExtractedSubjectDraft portuguese = draft.subjects().getFirst();
        assertThat(portuguese.name()).isEqualTo("Língua Portuguesa");
        assertThat(portuguese.colorHex()).matches("^#[0-9A-F]{6}$");
        assertThat(portuguese.weight()).isEqualTo(3);
        assertThat(portuguese.topics()).hasSize(4);
        assertThat(portuguese.topics().get(0)).isEqualTo("Compreensão de Textos");
        assertThat(portuguese.topics().get(1)).isEqualTo("Crase");
        assertThat(portuguese.topics().get(2).length()).isLessThanOrEqualTo(Topic.MAX_NAME_LENGTH);
        assertThat(portuguese.topics().get(3)).isEqualTo("Pontuação");

        ExtractedStudyPlanResponse.ExtractedSubjectDraft admin = draft.subjects().get(1);
        assertThat(admin.name()).isEqualTo("Direito Administrativo");
        assertThat(admin.weight()).isEqualTo(2);
        assertThat(admin.colorHex()).isNotEqualTo(portuguese.colorHex());

        verify(studyPlanRepository, never()).saveAndFlush(any());
        assertThat(logs).singleElement().satisfies(l -> assertThat(l.getStatus()).isEqualTo(AiUsageStatus.COMPLETED));
    }

    @Test
    void rejectsEmptyAiResultAndPreservesQuotaOnProviderFailure() {
        User freeStudent = createStudent(PlanType.FREE, true);
        when(studyPlanRepository.countByUserId(freeStudent.getId())).thenReturn(0L);

        aiClient.setNextFailure(new ServiceUnavailableException("Timeout Gemini"));
        assertThatThrownBy(() -> service.extractFromText(freeStudent.getId(), VALID_EDITAL_TEXT))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThat(logs).singleElement().satisfies(l -> assertThat(l.getStatus()).isEqualTo(AiUsageStatus.FAILED));

        aiClient.setNextResponseJson("{\"suggestedPlanName\":\"Vazio\",\"subjects\":[]}");
        assertThatThrownBy(() -> service.extractFromText(freeStudent.getId(), VALID_EDITAL_TEXT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("matérias");

        // Resposta inválida/vazia da IA não deve queimar a única cota Free: nova tentativa válida funciona!
        assertThat(logs).hasSize(2);
        assertThat(logs).allSatisfy(l -> assertThat(l.getStatus()).isEqualTo(AiUsageStatus.FAILED));

        aiClient.setNextResponseJson("""
                {
                  "suggestedPlanName": "Recuperado",
                  "subjects": [
                    { "name": "Informática", "suggestedWeight": 2, "topics": ["Redes"] }
                  ]
                }
                """);
        ExtractedStudyPlanResponse retried = service.extractFromText(freeStudent.getId(), VALID_EDITAL_TEXT);
        assertThat(retried.suggestedPlanName()).isEqualTo("Recuperado");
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
        private final AtomicReference<String> nextResponseJson = new AtomicReference<>("{\"subjects\":[]}");
        private final AtomicReference<RuntimeException> nextFailure = new AtomicReference<>();

        void setNextResponseJson(String json) {
            nextResponseJson.set(json);
        }

        void setNextFailure(RuntimeException ex) {
            nextFailure.set(ex);
        }

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public AiGenerationResult generate(String modelName, AiGenerationRequest request) {
            invocations++;
            RuntimeException failure = nextFailure.getAndSet(null);
            if (failure != null) {
                throw failure;
            }
            return new AiGenerationResult(nextResponseJson.get(), 400, 120, 520);
        }
    }
}
