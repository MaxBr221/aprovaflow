package com.aprovaflow.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.study.FlashcardType;
import com.aprovaflow.study.ReviewScheduleRepository;
import com.aprovaflow.study.ReviewStatus;
import com.aprovaflow.study.ReviewTopicRow;
import com.aprovaflow.study.TopicErrorNoteRepository;
import com.aprovaflow.study.TopicErrorNoteRow;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
class AiMiniMockExamServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-31T16:00:00Z");
    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private UserRepository userRepository;
    private AiUsageLogRepository usageLogRepository;
    private TopicErrorNoteRepository errorNoteRepository;
    private ReviewScheduleRepository reviewScheduleRepository;
    private PlanLimitsPolicy planLimitsPolicy;
    private StubAiClient aiClient;
    private AiMiniMockExamService service;
    private Map<UUID, User> users;
    private List<AiUsageLog> logs;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        users = new HashMap<>();
        logs = new ArrayList<>();
        userRepository = mock(UserRepository.class);
        usageLogRepository = mock(AiUsageLogRepository.class);
        errorNoteRepository = mock(TopicErrorNoteRepository.class);
        reviewScheduleRepository = mock(ReviewScheduleRepository.class);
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

        service = new AiMiniMockExamService(
                errorNoteRepository,
                reviewScheduleRepository,
                planLimitsPolicy,
                gatewayService,
                new ObjectMapper());
    }

    @Test
    void blocksFreeUsersWithoutConsumingQuotaAndRequiresWeaknessHistoryForPro() {
        User free = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(free, "id", UUID.randomUUID());
        free.markEmailVerified(NOW);
        users.put(free.getId(), free);

        assertThatThrownBy(() -> service.generate(
                free.getId(),
                new GenerateMiniMockExamAiRequest(null, MiniMockExamBoardStyle.CEBRASPE, 4)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");
        assertThat(logs).isEmpty();

        User pro = User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(pro, "id", UUID.randomUUID());
        pro.markEmailVerified(NOW);
        pro.updatePlanType(PlanType.PRO, NOW);
        users.put(pro.getId(), pro);

        when(errorNoteRepository.findRowsByUserId(pro.getId(), null)).thenReturn(List.of());
        when(reviewScheduleRepository.findReviewRowsByUserId(pro.getId())).thenReturn(List.of());

        assertThatThrownBy(() -> service.generate(
                pro.getId(),
                new GenerateMiniMockExamAiRequest(null, MiniMockExamBoardStyle.CEBRASPE, 3)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Caderno de Erros");
        assertThat(logs).isEmpty();
    }

    @Test
    void proUserGeneratesCebraspeAndMultipleChoiceQuestionsLinkedToWeakTopics() {
        User pro = User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW);
        ReflectionTestUtils.setField(pro, "id", UUID.randomUUID());
        pro.markEmailVerified(NOW);
        pro.updatePlanType(PlanType.PRO, NOW);
        users.put(pro.getId(), pro);

        UUID subjectId = UUID.randomUUID();
        UUID topicId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();

        TopicErrorNoteRow errorRow = new TopicErrorNoteRow(
                UUID.randomUUID(),
                topicId,
                "Atos Administrativos",
                subjectId,
                "Direito Administrativo",
                "#0EA5E9",
                "Não cabe convalidação quando houver vício de finalidade.",
                "Art. 55 da Lei 9.784/99 permite sanar apenas competência não exclusiva e forma não essencial.",
                null,
                false,
                null,
                NOW.minusSeconds(3600),
                NOW.minusSeconds(3600),
                FlashcardType.BASIC,
                "Correto",
                BigDecimal.valueOf(2.5),
                0,
                0,
                1,
                LocalDate.of(2026, 12, 31),
                null);
        ReviewTopicRow criticalRow = new ReviewTopicRow(
                UUID.randomUUID(),
                topicId,
                "Atos Administrativos",
                null,
                subjectId,
                "Direito Administrativo",
                "#0EA5E9",
                planId,
                "Polícia Federal",
                BigDecimal.valueOf(45.0),
                ReviewStatus.CRITICAL,
                NOW.minusSeconds(7200),
                LocalDate.of(2026, 12, 31),
                20L,
                9L);

        when(errorNoteRepository.findRowsByUserId(pro.getId(), null)).thenReturn(List.of(errorRow));
        when(reviewScheduleRepository.findReviewRowsByUserId(pro.getId())).thenReturn(List.of(criticalRow));

        aiClient.nextText = """
                {
                  "questions": [
                    {
                      "topicIndex": 1,
                      "statement": "Julgue o item à luz da Lei 9.784/1999: o vício de competência em razão da pessoa, ainda que exclusiva, admite convalidação pela autoridade superior.",
                      "options": ["Certo", "Errado"],
                      "correctOptionIndex": 1,
                      "explanation": "Errado. Somente vício de competência não exclusiva (sujeito) e forma não essencial admitem convalidação.",
                      "trapHighlight": "Competência exclusiva NÃO pode ser convalidada."
                    },
                    {
                      "topicIndex": 1,
                      "statement": "Julgue o item: a revogação de ato administrativo válido opera efeitos ex nunc.",
                      "options": ["C", "E"],
                      "correctOptionIndex": 0,
                      "explanation": "Certo. A revogação não retroage e respeita os direitos adquiridos.",
                      "trapHighlight": "Revogação = ex nunc; anulação = ex tunc."
                    }
                  ]
                }
                """;

        GenerateMiniMockExamAiResponse cebraspe = service.generate(
                pro.getId(),
                new GenerateMiniMockExamAiRequest(null, MiniMockExamBoardStyle.CEBRASPE, 4));

        assertThat(cebraspe.boardStyle()).isEqualTo(MiniMockExamBoardStyle.CEBRASPE);
        assertThat(cebraspe.questions()).hasSize(2);
        assertThat(cebraspe.questions().getFirst().topicId()).isEqualTo(topicId);
        assertThat(cebraspe.questions().getFirst().options()).containsExactly("Certo", "Errado");
        assertThat(cebraspe.questions().getFirst().correctOptionIndex()).isEqualTo(1);
        assertThat(cebraspe.questions().get(1).options()).containsExactly("Certo", "Errado");
        assertThat(aiClient.lastPrompt).contains("Atos Administrativos");
        assertThat(aiClient.lastPrompt).contains("Não cabe convalidação");
        assertThat(logs).hasSize(1);
        assertThat(logs.getFirst().getAction()).isEqualTo("MINI_MOCK_EXAM");

        aiClient.nextText = """
                {
                  "questions": [
                    {
                      "topicIndex": 1,
                      "statement": "Assinale a alternativa correta sobre convalidação no processo administrativo federal.",
                      "options": [
                        "A) É obrigatória mesmo com lesão ao interesse público.",
                        "B) É faculdade quando não houver lesão ao interesse público nem prejuízo a terceiros.",
                        "C) Atinge vícios de objeto e motivo.",
                        "D) Só pode ser declarada pelo Poder Judiciário."
                      ],
                      "correctOptionIndex": 1,
                      "explanation": "Alternativa B correta conforme art. 55 da Lei 9.784/1999.",
                      "trapHighlight": "Vício sanável exige ausência de lesão ao interesse público."
                    }
                  ]
                }
                """;

        GenerateMiniMockExamAiResponse fvg = service.generate(
                pro.getId(),
                new GenerateMiniMockExamAiRequest(subjectId, MiniMockExamBoardStyle.MULTIPLE_CHOICE, 3));

        assertThat(fvg.boardStyle()).isEqualTo(MiniMockExamBoardStyle.MULTIPLE_CHOICE);
        assertThat(fvg.questions()).hasSize(1);
        assertThat(fvg.questions().getFirst().options()).hasSize(4);
        assertThat(fvg.questions().getFirst().correctOptionIndex()).isEqualTo(1);
        assertThat(logs).hasSize(2);
    }

    private static final class StubAiClient implements AiClient {
        String nextText = "{}";
        String lastPrompt;

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public AiGenerationResult generate(String modelName, AiGenerationRequest request) {
            this.lastPrompt = request.prompt();
            return new AiGenerationResult(nextText, 120, 220, 340);
        }
    }
}
