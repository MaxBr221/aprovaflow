package com.aprovaflow.ai;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.study.ReviewItemResponse;
import com.aprovaflow.study.ReviewScheduleRepository;
import com.aprovaflow.study.ReviewStatus;
import com.aprovaflow.study.ReviewTopicRow;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AiCriticalTopicSummaryService {

    private static final String TOPIC_NOT_FOUND = "Tópico não encontrado.";
    private static final String INVALID_AI_RESPONSE =
            "A IA não retornou um checklist válido para este tópico. Sua cota mensal não foi consumida.";
    private static final int MAX_DIAGNOSIS_LENGTH = 500;
    private static final int MAX_ITEM_LENGTH = 220;
    private static final int MAX_PRACTICE_LENGTH = 350;

    private static final String SYSTEM_INSTRUCTION = """
            Você é um mentor estratégico de concursos públicos brasileiros.
            Gere um checklist prático e enxuto para destravar UM tópico específico em estado crítico de revisão:
            1. diagnosis: explique em 1-2 frases objetivas onde focar dado o acerto e histórico.
            2. reviewChecklist: 2 a 5 pontos práticos e específicos para revisar o conteúdo do tópico antes de refazer questões.
            3. memoryTraps: 1 a 4 pegadinhas clássicas de banca ou confusões recorrentes nesse tópico.
            4. practiceFocus: 1 recomendação imediata de sessão curta de questões comentadas após a revisão.
            Não invente estatísticas novas; atenha-se ao tópico e dados fornecidos no prompt.
            """;

    private static final Map<String, Object> RESPONSE_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "diagnosis", Map.of("type", "string"),
                    "reviewChecklist", Map.of(
                            "type", "array",
                            "items", Map.of("type", "string")),
                    "memoryTraps", Map.of(
                            "type", "array",
                            "items", Map.of("type", "string")),
                    "practiceFocus", Map.of("type", "string")),
            "required", List.of("diagnosis", "reviewChecklist", "memoryTraps", "practiceFocus"));

    private final TopicRepository topicRepository;
    private final ReviewScheduleRepository reviewScheduleRepository;
    private final AiGatewayService aiGatewayService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AiCriticalTopicSummaryService(
            TopicRepository topicRepository,
            ReviewScheduleRepository reviewScheduleRepository,
            AiGatewayService aiGatewayService,
            ObjectMapper objectMapper,
            Clock clock) {
        this.topicRepository = topicRepository;
        this.reviewScheduleRepository = reviewScheduleRepository;
        this.aiGatewayService = aiGatewayService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public CriticalTopicSummaryResponse summarize(UUID currentUserId, UUID topicId) {
        UserOwnedResources.requireOwned(
                topicRepository.findByIdAndUserId(topicId, currentUserId),
                TOPIC_NOT_FOUND);

        ReviewTopicRow row = reviewScheduleRepository
                .findReviewRowByUserIdAndTopicId(currentUserId, topicId)
                .filter(candidate -> candidate.status() == ReviewStatus.CRITICAL)
                .orElseThrow(() -> new BusinessRuleException(
                        "O checklist rápido de revisão por IA está disponível apenas para tópicos em estado Crítico."));

        LocalDate todayUtc = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        ReviewItemResponse reviewItem = ReviewItemResponse.from(row, todayUtc);

        AiGenerationRequest request = new AiGenerationRequest(
                buildPrompt(reviewItem),
                SYSTEM_INSTRUCTION,
                RESPONSE_SCHEMA);

        AiGatewayService.ParsedExecution<ParsedChecklist> execution = aiGatewayService.executeAndParse(
                currentUserId,
                AiOperation.ANALYSIS,
                "CRITICAL_TOPIC_SUMMARY",
                request,
                raw -> parseChecklist(raw.text()));

        ParsedChecklist checklist = execution.payload();
        return new CriticalTopicSummaryResponse(
                execution.execution().usageLogId(),
                execution.execution().modelTier(),
                execution.execution().modelName(),
                reviewItem.topicId(),
                reviewItem.topicName(),
                reviewItem.subjectName(),
                reviewItem.accuracyRate(),
                reviewItem.totalQuestionsAttempted(),
                checklist.diagnosis(),
                checklist.reviewChecklist(),
                checklist.memoryTraps(),
                checklist.practiceFocus());
    }

    private static String buildPrompt(ReviewItemResponse item) {
        String accuracyText = item.accuracyRate() != null
                ? item.accuracyRate() + "%"
                : "sem questões registradas";
        String dueState = item.overdue()
                ? "atrasada (data sugerida " + item.nextReviewDate() + ")"
                : "agendada para " + item.nextReviewDate();

        return """
                Edital: %s
                Matéria: %s
                Tópico Crítico: %s
                Taxa de acerto atual: %s (%d acertos em %d questões)
                Status da revisão: %s
                Gere o diagnóstico, checklist rápido, pegadinhas comuns e foco prático imediato em português.
                """.formatted(
                item.planName(),
                item.subjectName(),
                item.topicName(),
                accuracyText,
                item.totalQuestionsCorrect(),
                item.totalQuestionsAttempted(),
                dueState);
    }

    private ParsedChecklist parseChecklist(String rawJson) {
        JsonNode root = AiStructuredJsonSupport.parseObject(objectMapper, rawJson, INVALID_AI_RESPONSE);
        String diagnosis = AiStructuredJsonSupport.requireBoundedText(
                root, "diagnosis", MAX_DIAGNOSIS_LENGTH, INVALID_AI_RESPONSE);
        List<String> reviewChecklist = AiStructuredJsonSupport.readBoundedStringList(
                root.path("reviewChecklist"), 6, MAX_ITEM_LENGTH);
        if (reviewChecklist.isEmpty()) {
            throw new BusinessRuleException(INVALID_AI_RESPONSE);
        }
        List<String> memoryTraps = AiStructuredJsonSupport.readBoundedStringList(
                root.path("memoryTraps"), 5, MAX_ITEM_LENGTH);
        String practiceFocus = AiStructuredJsonSupport.readOptionalBoundedText(
                root, "practiceFocus", MAX_PRACTICE_LENGTH);
        if (practiceFocus == null) {
            practiceFocus = "Resolver de 15 a 20 questões comentadas para validar a evolução deste tópico.";
        }
        return new ParsedChecklist(diagnosis, reviewChecklist, memoryTraps, practiceFocus);
    }

    private record ParsedChecklist(
            String diagnosis,
            List<String> reviewChecklist,
            List<String> memoryTraps,
            String practiceFocus) {}
}
