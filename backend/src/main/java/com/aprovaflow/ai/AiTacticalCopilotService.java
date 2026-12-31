package com.aprovaflow.ai;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.dashboard.AnalyticsResponse;
import com.aprovaflow.dashboard.AnalyticsService;
import com.aprovaflow.dashboard.SubjectAccuracyResponse;
import com.aprovaflow.mockexam.MockExamOverviewResponse;
import com.aprovaflow.mockexam.MockExamService;
import com.aprovaflow.plan.StudyPlan;
import com.aprovaflow.plan.StudyPlanRepository;
import com.aprovaflow.study.FatigueThermometerResponse;
import com.aprovaflow.study.ReviewItemResponse;
import com.aprovaflow.study.ReviewQueryService;
import com.aprovaflow.study.ReviewStatus;
import com.aprovaflow.study.ReviewsResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AiTacticalCopilotService {

    private static final String INVALID_AI_RESPONSE =
            "A IA não retornou um plano tático estruturado válido. Sua cota mensal não foi consumida.";
    private static final int MAX_HEADLINE_LENGTH = 160;
    private static final int MAX_SUMMARY_LENGTH = 550;
    private static final int MAX_ACTION_TEXT_LENGTH = 220;
    private static final int MAX_GUIDANCE_LENGTH = 360;
    private static final int MAX_PRIORITIES = 6;

    private static final String SYSTEM_INSTRUCTION = """
            Você é um copiloto tático de estudos para concursos públicos brasileiros.
            Com base EXCLUSIVA nas métricas determinísticas fornecidas:
            1. headline: frase curta com o principal foco tático da semana.
            2. summary: diagnóstico objetivo de 2 frases cruzando ritmo, matérias mais fracas, revisões e fadiga.
            3. priorities: até 5 matérias prioritárias com ação prática, justificativa baseada nos números e percentual sugerido (0 a 100).
            4. weeklyActions: 3 a 5 passos concretos para executar nos próximos 7 dias.
            5. fatigueGuidance: orientação objetiva para gerenciar sessões contínuas e pausas conforme o Termômetro de Fadiga.
            Nunca recalcule notas nem invente matérias fora dos dados informados.
            """;

    private static final Map<String, Object> RESPONSE_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "headline", Map.of("type", "string"),
                    "summary", Map.of("type", "string"),
                    "priorities", Map.of(
                            "type", "array",
                            "items", Map.of(
                                    "type", "object",
                                    "properties", Map.of(
                                            "subjectName", Map.of("type", "string"),
                                            "action", Map.of("type", "string"),
                                            "reason", Map.of("type", "string"),
                                            "suggestedHoursPercentage", Map.of("type", "integer")),
                                    "required", List.of(
                                            "subjectName", "action", "reason", "suggestedHoursPercentage"))),
                    "weeklyActions", Map.of(
                            "type", "array",
                            "items", Map.of("type", "string")),
                    "fatigueGuidance", Map.of("type", "string")),
            "required", List.of("headline", "summary", "priorities", "weeklyActions", "fatigueGuidance"));

    private final AnalyticsService analyticsService;
    private final ReviewQueryService reviewQueryService;
    private final StudyPlanRepository studyPlanRepository;
    private final MockExamService mockExamService;
    private final AiGatewayService aiGatewayService;
    private final ObjectMapper objectMapper;

    public AiTacticalCopilotService(
            AnalyticsService analyticsService,
            ReviewQueryService reviewQueryService,
            StudyPlanRepository studyPlanRepository,
            MockExamService mockExamService,
            AiGatewayService aiGatewayService,
            ObjectMapper objectMapper) {
        this.analyticsService = analyticsService;
        this.reviewQueryService = reviewQueryService;
        this.studyPlanRepository = studyPlanRepository;
        this.mockExamService = mockExamService;
        this.aiGatewayService = aiGatewayService;
        this.objectMapper = objectMapper;
    }

    public TacticalPlanResponse generatePlan(UUID currentUserId, String rawRange) {
        AnalyticsResponse analytics = analyticsService.getAnalytics(currentUserId, rawRange);
        if (analytics.totalDurationSeconds() <= 0L) {
            throw new BusinessRuleException(
                    "Registre ao menos uma sessão de estudo no período selecionado para gerar seu plano tático.");
        }

        ReviewsResponse reviews = reviewQueryService.list(currentUserId, null, false);
        Optional<StudyPlan> activePlan = studyPlanRepository.findByUserIdAndActiveTrue(currentUserId);
        MockExamOverviewResponse mockExams = activePlan.isPresent()
                ? mockExamService.listOverview(currentUserId, activePlan.get().getId())
                : null;

        BigDecimal latestMockPercentage = (mockExams == null || mockExams.items().isEmpty())
                ? null
                : mockExams.items().getLast().netPercentage();

        TacticalPlanResponse.MetricsSnapshot snapshot = new TacticalPlanResponse.MetricsSnapshot(
                analytics.totalHours(),
                analytics.averageQuestionsPerHour(),
                reviews.counts().critical(),
                reviews.counts().dueToday(),
                analytics.fatigueThermometer().level(),
                mockExams != null ? mockExams.planName() : null,
                mockExams != null ? mockExams.daysUntilExam() : null,
                latestMockPercentage);

        AiGenerationRequest request = new AiGenerationRequest(
                buildPrompt(analytics, reviews, mockExams, latestMockPercentage),
                SYSTEM_INSTRUCTION,
                RESPONSE_SCHEMA);

        AiGatewayService.ParsedExecution<ParsedPlan> execution = aiGatewayService.executeAndParse(
                currentUserId,
                AiOperation.ANALYSIS,
                "TACTICAL_PLAN",
                request,
                raw -> parsePlan(raw.text(), analytics.fatigueThermometer()));

        ParsedPlan parsed = execution.payload();
        return new TacticalPlanResponse(
                execution.execution().usageLogId(),
                execution.execution().modelTier(),
                execution.execution().modelName(),
                analytics.range(),
                parsed.headline(),
                parsed.summary(),
                parsed.priorities(),
                parsed.weeklyActions(),
                parsed.fatigueGuidance(),
                snapshot);
    }

    private static String buildPrompt(
            AnalyticsResponse analytics,
            ReviewsResponse reviews,
            MockExamOverviewResponse mockExams,
            BigDecimal latestMockPercentage) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("Período analisado: ").append(analytics.range())
                .append(" (").append(analytics.startDate()).append(" a ").append(analytics.endDate()).append(")\n");
        prompt.append("Horas líquidas: ").append(analytics.totalHours()).append("h | ")
                .append("Questões: ").append(analytics.totalQuestionsCorrect())
                .append("/").append(analytics.totalQuestionsAttempted())
                .append(" | Ritmo: ").append(analytics.averageQuestionsPerHour()).append(" q/h\n");

        prompt.append("\nRanking de matérias (da mais fraca à mais forte):\n");
        if (analytics.subjectAccuracy().isEmpty()) {
            prompt.append("- Nenhuma sessão com questões respondidas no período.\n");
        } else {
            for (SubjectAccuracyResponse subject : analytics.subjectAccuracy()) {
                prompt.append("- ").append(subject.subjectName())
                        .append(": ").append(subject.accuracyRate()).append("% (")
                        .append(subject.questionsCorrect()).append("/").append(subject.questionsAttempted())
                        .append(" questões)\n");
            }
        }

        List<ReviewItemResponse> criticalItems = reviews.grouped().getOrDefault(ReviewStatus.CRITICAL, List.of());
        List<ReviewItemResponse> attentionItems = reviews.grouped().getOrDefault(ReviewStatus.ATTENTION, List.of());
        prompt.append("\nRevisões inteligentes: Crítico=").append(reviews.counts().critical())
                .append(", Atenção=").append(reviews.counts().attention())
                .append(", Vencidas/Hoje=").append(reviews.counts().dueToday()).append("\n");
        Comparator<ReviewItemResponse> urgencyOrder = Comparator
                .comparing(ReviewItemResponse::overdue).reversed()
                .thenComparing(Comparator.comparing(ReviewItemResponse::dueToday).reversed());
        criticalItems.stream()
                .sorted(urgencyOrder)
                .limit(8)
                .forEach(item -> appendReviewItemLine(prompt, "Crítico", item));
        attentionItems.stream()
                .sorted(urgencyOrder)
                .limit(5)
                .forEach(item -> appendReviewItemLine(prompt, "Atenção", item));

        FatigueThermometerResponse fatigue = analytics.fatigueThermometer();
        prompt.append("\nTermômetro de Fadiga: nível=").append(fatigue.level())
                .append(", maior sessão contínua=").append(fatigue.maxContinuousMinutes()).append(" min")
                .append(", variação pós-60min=")
                .append(fatigue.accuracyDropPoints() != null ? fatigue.accuracyDropPoints() + " p.p." : "N/A")
                .append(", mensagem=").append(fatigue.message()).append("\n");

        if (mockExams != null && mockExams.planName() != null) {
            prompt.append("\nEdital ativo: ").append(mockExams.planName());
            if (mockExams.daysUntilExam() != null) {
                prompt.append(" | dias até a prova: ").append(mockExams.daysUntilExam());
            }
            if (latestMockPercentage != null) {
                prompt.append(" | último simulado: ").append(latestMockPercentage)
                        .append("% líquido (média ").append(mockExams.averageNetPercentage()).append("%)");
            }
            prompt.append("\n");
        }
        return prompt.toString();
    }

    private static void appendReviewItemLine(StringBuilder prompt, String label, ReviewItemResponse item) {
        prompt.append("- ").append(label).append(": ")
                .append(item.topicName()).append(" [").append(item.subjectName()).append("] ")
                .append(item.accuracyRate() != null ? item.accuracyRate() + "%" : "sem questões");
        if (item.overdue()) {
            prompt.append(" (atrasada)");
        } else if (item.dueToday()) {
            prompt.append(" (para hoje)");
        }
        prompt.append("\n");
    }

    private ParsedPlan parsePlan(String rawJson, FatigueThermometerResponse fatigue) {
        JsonNode root = AiStructuredJsonSupport.parseObject(objectMapper, rawJson, INVALID_AI_RESPONSE);
        String headline = AiStructuredJsonSupport.requireBoundedText(
                root, "headline", MAX_HEADLINE_LENGTH, INVALID_AI_RESPONSE);
        String summary = AiStructuredJsonSupport.requireBoundedText(
                root, "summary", MAX_SUMMARY_LENGTH, INVALID_AI_RESPONSE);

        List<TacticalPlanResponse.SubjectPriorityAction> priorities = parsePriorities(root.path("priorities"));
        List<String> weeklyActions = AiStructuredJsonSupport.readBoundedStringList(
                root.path("weeklyActions"), 6, MAX_ACTION_TEXT_LENGTH);
        if (priorities.isEmpty() || weeklyActions.isEmpty()) {
            throw new BusinessRuleException(INVALID_AI_RESPONSE);
        }

        String fatigueGuidance = AiStructuredJsonSupport.readOptionalBoundedText(
                root, "fatigueGuidance", MAX_GUIDANCE_LENGTH);
        if (fatigueGuidance == null) {
            fatigueGuidance = AiStructuredJsonSupport.sanitizeBounded(fatigue.message(), MAX_GUIDANCE_LENGTH);
        }
        return new ParsedPlan(headline, summary, priorities, weeklyActions, fatigueGuidance);
    }

    private static List<TacticalPlanResponse.SubjectPriorityAction> parsePriorities(JsonNode prioritiesNode) {
        if (prioritiesNode == null || !prioritiesNode.isArray()) {
            return List.of();
        }
        List<TacticalPlanResponse.SubjectPriorityAction> list = new ArrayList<>();
        for (JsonNode entry : prioritiesNode) {
            if (!entry.isObject()) {
                continue;
            }
            String subjectName = AiStructuredJsonSupport.readOptionalBoundedText(entry, "subjectName", 150);
            String action = AiStructuredJsonSupport.readOptionalBoundedText(entry, "action", MAX_ACTION_TEXT_LENGTH);
            String reason = AiStructuredJsonSupport.readOptionalBoundedText(entry, "reason", MAX_ACTION_TEXT_LENGTH);
            if (subjectName == null || action == null || reason == null) {
                continue;
            }
            int pct = Math.max(0, Math.min(100, entry.path("suggestedHoursPercentage").asInt(25)));
            list.add(new TacticalPlanResponse.SubjectPriorityAction(subjectName, action, reason, pct));
            if (list.size() >= MAX_PRIORITIES) {
                break;
            }
        }
        return List.copyOf(list);
    }

    private record ParsedPlan(
            String headline,
            String summary,
            List<TacticalPlanResponse.SubjectPriorityAction> priorities,
            List<String> weeklyActions,
            String fatigueGuidance) {}
}
