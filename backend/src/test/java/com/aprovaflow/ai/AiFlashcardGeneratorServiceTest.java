package com.aprovaflow.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.plan.Subject;
import com.aprovaflow.plan.SubjectRepository;
import com.aprovaflow.plan.Topic;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.study.FlashcardType;
import com.aprovaflow.user.PlanLimitsPolicy;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
class AiFlashcardGeneratorServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-31T15:00:00Z");
    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private UserRepository userRepository;
    private AiUsageLogRepository usageLogRepository;
    private TopicRepository topicRepository;
    private SubjectRepository subjectRepository;
    private PlanLimitsPolicy planLimitsPolicy;
    private StubAiClient aiClient;
    private AiFlashcardGeneratorService service;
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
        subjectRepository = mock(SubjectRepository.class);
        planLimitsPolicy = new PlanLimitsPolicy(userRepository, clock);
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
                    .filter(l -> l.getStatus() == AiUsageStatus.COMPLETED
                            || l.getStatus() == AiUsageStatus.PENDING)
                    .count();
        });

        AiProperties props = AiTestFixtures.defaultProperties(true, "gemini-key");
        AiGatewayService gatewayService = new AiGatewayService(
                new AiQuotaReservationService(userRepository, usageLogRepository, props, clock),
                aiClient,
                props);

        service = new AiFlashcardGeneratorService(
                topicRepository,
                subjectRepository,
                planLimitsPolicy,
                gatewayService,
                new ObjectMapper());
    }

    @Test
    void proUserGeneratesBasicAndClozeDraftsForTopicAndConsumesOneAnalysisQuota() {
        User pro = User.createLocal("Carlos", "carlos@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(pro, "id", UUID.randomUUID());
        pro.markEmailVerified(NOW);
        pro.updatePlanType(PlanType.PRO, NOW);
        users.put(pro.getId(), pro);

        UUID planId = UUID.randomUUID();
        Subject subject = Subject.create(planId, pro.getId(), "Direito Constitucional", "#059669", 3, 0, NOW);
        ReflectionTestUtils.setField(subject, "id", UUID.randomUUID());
        Topic topic = Topic.create(subject.getId(), pro.getId(), "Remédios Constitucionais", null, 0, NOW);
        ReflectionTestUtils.setField(topic, "id", UUID.randomUUID());

        when(topicRepository.findByIdAndUserId(topic.getId(), pro.getId())).thenReturn(Optional.of(topic));
        when(subjectRepository.findByIdAndUserId(subject.getId(), pro.getId())).thenReturn(Optional.of(subject));

        aiClient.nextText = """
                {
                  "cards": [
                    {
                      "summary": "O mandado de segurança protege direito líquido e certo não amparado por HC ou HD?",
                      "answer": "Sim (CF art. 5º, LXIX).",
                      "details": "Exige prova pré-constituída, sem dilação probatória.",
                      "cardType": "BASIC"
                    },
                    {
                      "summary": "O prazo decadencial para impetrar mandado de segurança é de {{120 dias}}.",
                      "answer": "120 dias",
                      "details": "Lei 12.016/2009, art. 23.",
                      "cardType": "CLOZE"
                    }
                  ]
                }
                """;

        GenerateFlashcardsAiResponse response = service.generate(
                pro.getId(),
                new GenerateFlashcardsAiRequest(
                        topic.getId(),
                        "Mandado de segurança protege direito líquido e certo no prazo de 120 dias.",
                        null,
                        5));

        assertThat(response.modelTier()).isEqualTo(AiModelTier.STANDARD);
        assertThat(response.cards()).hasSize(2);
        assertThat(response.cards().get(0).cardType()).isEqualTo(FlashcardType.BASIC);
        assertThat(response.cards().get(0).answer()).isEqualTo("Sim (CF art. 5º, LXIX).");
        assertThat(response.cards().get(1).cardType()).isEqualTo(FlashcardType.CLOZE);
        assertThat(response.cards().get(1).summary()).contains("{{120 dias}}");
        assertThat(aiClient.lastPrompt).contains("Remédios Constitucionais");
        assertThat(aiClient.lastPrompt).contains("Direito Constitucional");
        assertThat(logs).hasSize(1);
        assertThat(logs.getFirst().getAction()).isEqualTo("FLASHCARD_GENERATION");
        assertThat(logs.getFirst().getStatus()).isEqualTo(AiUsageStatus.COMPLETED);
    }

    @Test
    void blocksFreeUserFromRequestingClozeWithoutConsumingQuotaAndSanitizesFreeToBasic() {
        User free = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(free, "id", UUID.randomUUID());
        free.markEmailVerified(NOW);
        users.put(free.getId(), free);

        assertThatThrownBy(() -> service.generate(
                free.getId(),
                new GenerateFlashcardsAiRequest(
                        null,
                        "Texto base de direito administrativo sobre atos administrativos.",
                        FlashcardType.CLOZE,
                        3)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");
        assertThat(logs).isEmpty();

        // Mesmo que o LLM devolva CLOZE no modo Free, normaliza com segurança para BASIC removendo chaves
        aiClient.nextText = """
                {
                  "cards": [
                    {
                      "summary": "A revogação do ato válido ocorre por {{conveniência e oportunidade}}.",
                      "answer": "Mérito administrativo",
                      "details": "Súmula 473 do STF.",
                      "cardType": "CLOZE"
                    }
                  ]
                }
                """;

        GenerateFlashcardsAiResponse freeResponse = service.generate(
                free.getId(),
                new GenerateFlashcardsAiRequest(
                        null,
                        "Texto base sobre revogação e anulação de atos administrativos.",
                        FlashcardType.BASIC,
                        3));

        assertThat(freeResponse.modelTier()).isEqualTo(AiModelTier.ECONOMIC);
        assertThat(freeResponse.cards()).hasSize(1);
        assertThat(freeResponse.cards().getFirst().cardType()).isEqualTo(FlashcardType.BASIC);
        assertThat(freeResponse.cards().getFirst().summary())
                .isEqualTo("A revogação do ato válido ocorre por conveniência e oportunidade.");
    }

    @Test
    void validatesTopicOwnershipAndRollsBackQuotaOnMalformedResponse() {
        User pro = User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(pro, "id", UUID.randomUUID());
        pro.markEmailVerified(NOW);
        pro.updatePlanType(PlanType.PRO, NOW);
        users.put(pro.getId(), pro);

        UUID otherTopic = UUID.randomUUID();
        when(topicRepository.findByIdAndUserId(otherTopic, pro.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.generate(
                pro.getId(),
                new GenerateFlashcardsAiRequest(
                        otherTopic,
                        "Texto suficiente para testar posse do tópico selecionado.",
                        FlashcardType.BASIC,
                        3)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(logs).isEmpty();

        aiClient.nextText = "{malformed";
        assertThatThrownBy(() -> service.generate(
                pro.getId(),
                new GenerateFlashcardsAiRequest(
                        null,
                        "Artigo 5º da Constituição garante ampla defesa e contraditório.",
                        FlashcardType.BASIC,
                        3)))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(logs).hasSize(1);
        assertThat(logs.getFirst().getStatus()).isEqualTo(AiUsageStatus.FAILED);
    }

    @Test
    void blocksImageFlashcardGenerationForFreeWithoutConsumingQuotaAndAllowsForPro() {
        String samplePngBase64 =
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";
        User free = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(free, "id", UUID.randomUUID());
        free.markEmailVerified(NOW);
        users.put(free.getId(), free);

        assertThatThrownBy(() -> service.generate(
                free.getId(),
                new GenerateFlashcardsAiRequest(
                        null,
                        null,
                        FlashcardType.BASIC,
                        3,
                        samplePngBase64,
                        "image/png")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");
        assertThat(logs).isEmpty();

        User pro = User.createLocal("Carlos", "carlos@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(pro, "id", UUID.randomUUID());
        pro.markEmailVerified(NOW);
        pro.updatePlanType(PlanType.PRO, NOW);
        users.put(pro.getId(), pro);

        aiClient.nextText = """
                {
                  "cards": [
                    {
                      "summary": "Na incompetência relativa do ato administrativo é cabível {{convalidação}}.",
                      "answer": "Sim, desde que não haja lesão ao interesse público nem prejuízo a terceiros.",
                      "details": "Lei 9.784/1999, art. 55.",
                      "cardType": "CLOZE"
                    }
                  ]
                }
                """;

        GenerateFlashcardsAiResponse response = service.generate(
                pro.getId(),
                new GenerateFlashcardsAiRequest(
                        null,
                        "Questão FGV comentada",
                        null,
                        3,
                        samplePngBase64,
                        "image/png"));

        assertThat(response.cards()).hasSize(1);
        assertThat(response.cards().getFirst().cardType()).isEqualTo(FlashcardType.CLOZE);
        assertThat(aiClient.lastRequest.hasImage()).isTrue();
        assertThat(aiClient.lastRequest.imageMimeType()).isEqualTo("image/png");
        assertThat(aiClient.lastRequest.imageBase64()).isEqualTo(samplePngBase64);
        assertThat(logs).hasSize(1);
    }

    private static final class StubAiClient implements AiClient {
        String nextText = "{}";
        String lastPrompt;
        AiGenerationRequest lastRequest;

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public AiGenerationResult generate(String modelName, AiGenerationRequest request) {
            this.lastRequest = request;
            this.lastPrompt = request.prompt();
            return new AiGenerationResult(nextText, 50, 90, 140);
        }
    }
}
