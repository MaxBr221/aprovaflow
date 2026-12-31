package com.aprovaflow.ai;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.study.ReviewScheduleRepository;
import com.aprovaflow.study.ReviewStatus;
import com.aprovaflow.study.ReviewTopicRow;
import com.aprovaflow.study.TopicErrorNoteRepository;
import com.aprovaflow.study.TopicErrorNoteRow;
import com.aprovaflow.user.PlanLimitsPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AiMiniMockExamService {

    private static final int DEFAULT_QUESTION_COUNT = 4;
    private static final int MIN_QUESTION_COUNT = 3;
    private static final int MAX_QUESTION_COUNT = 5;
    private static final int MAX_STATEMENT_LENGTH = 1500;
    private static final int MAX_OPTION_LENGTH = 500;
    private static final int MAX_EXPLANATION_LENGTH = 1500;
    private static final int MAX_TRAP_LENGTH = 300;
    private static final int MAX_ERROR_NOTES_CONTEXT = 12;
    private static final int MAX_TOPICS_CONTEXT = 10;

    private static final String INVALID_AI_RESPONSE =
            "A IA não retornou questões válidas para o mini-simulado. Sua cota mensal não foi consumida.";

    private static final String SYSTEM_INSTRUCTION = """
            Você é uma banca examinadora sênior de concursos públicos brasileiros (Cebraspe, FGV, FCC).
            Com base nas anotações reais do Caderno de Erros e nos tópicos frágeis do aluno, crie questões INÉDITAS, com alto rigor jurídico/técnico e foco nas pegadinhas que o aluno errou recentemente.
            Regras para cada item em `questions`:
            - `topicIndex`: número inteiro (1..N) correspondente exatamente ao tópico listado no prompt.
            - `statement`: enunciado inédito e completo (máx. 1500 caracteres).
            - `options`:
              * Para estilo CEBRASPE: exatamente ["Certo", "Errado"].
              * Para estilo MULTIPLE_CHOICE: 4 ou 5 alternativas claras (A..D ou A..E).
            - `correctOptionIndex`: índice inteiro 0-based da alternativa correta em `options`.
            - `explanation`: comentário objetivo fundamentando o gabarito e explicando por que as incorretas falham.
            - `trapHighlight`: resumo curto da pegadinha de prova testada nesta questão.
            Não copie literalmente a anotação de erro: formule situações inéditas para testar se o aluno aprendeu.
            Retorne apenas JSON válido no schema definido, em português do Brasil.
            """;

    private static final Map<String, Object> RESPONSE_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "questions", Map.of(
                            "type", "array",
                            "items", Map.of(
                                    "type", "object",
                                    "properties", Map.of(
                                            "topicIndex", Map.of("type", "integer"),
                                            "statement", Map.of("type", "string"),
                                            "options", Map.of(
                                                    "type", "array",
                                                    "items", Map.of("type", "string")),
                                            "correctOptionIndex", Map.of("type", "integer"),
                                            "explanation", Map.of("type", "string"),
                                            "trapHighlight", Map.of("type", "string")),
                                    "required", List.of(
                                            "topicIndex",
                                            "statement",
                                            "options",
                                            "correctOptionIndex",
                                            "explanation")))),
            "required", List.of("questions"));

    private final TopicErrorNoteRepository errorNoteRepository;
    private final ReviewScheduleRepository reviewScheduleRepository;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final AiGatewayService aiGatewayService;
    private final ObjectMapper objectMapper;

    public AiMiniMockExamService(
            TopicErrorNoteRepository errorNoteRepository,
            ReviewScheduleRepository reviewScheduleRepository,
            PlanLimitsPolicy planLimitsPolicy,
            AiGatewayService aiGatewayService,
            ObjectMapper objectMapper) {
        this.errorNoteRepository = errorNoteRepository;
        this.reviewScheduleRepository = reviewScheduleRepository;
        this.planLimitsPolicy = planLimitsPolicy;
        this.aiGatewayService = aiGatewayService;
        this.objectMapper = objectMapper;
    }

    public GenerateMiniMockExamAiResponse generate(
            UUID currentUserId,
            GenerateMiniMockExamAiRequest request) {
        planLimitsPolicy.requireMiniMockExamAiAllowed(currentUserId);

        UUID subjectFilter = request != null ? request.subjectId() : null;
        MiniMockExamBoardStyle boardStyle = request != null && request.boardStyle() != null
                ? request.boardStyle()
                : MiniMockExamBoardStyle.CEBRASPE;
        int questionCount = request != null && request.questionCount() != null
                ? Math.min(MAX_QUESTION_COUNT, Math.max(MIN_QUESTION_COUNT, request.questionCount()))
                : DEFAULT_QUESTION_COUNT;

        List<TopicErrorNoteRow> pendingNotes = errorNoteRepository.findRowsByUserId(currentUserId, null)
                .stream()
                .filter(note -> !note.resolved())
                .filter(note -> subjectFilter == null || subjectFilter.equals(note.subjectId()))
                .limit(MAX_ERROR_NOTES_CONTEXT)
                .toList();

        List<ReviewTopicRow> priorityTopics = reviewScheduleRepository.findReviewRowsByUserId(currentUserId)
                .stream()
                .filter(row -> subjectFilter == null || subjectFilter.equals(row.subjectId()))
                .sorted(Comparator.comparingInt(AiMiniMockExamService::statusRank)
                        .thenComparing(ReviewTopicRow::nextReviewDate))
                .limit(MAX_TOPICS_CONTEXT)
                .toList();

        List<TopicCandidate> candidates = collectCandidates(pendingNotes, priorityTopics);
        if (candidates.isEmpty()) {
            throw new BusinessRuleException(
                    "Cadastre ao menos uma anotação no Caderno de Erros ou estude um tópico para gerar o mini-simulado inédito.");
        }

        AiGenerationRequest aiRequest = new AiGenerationRequest(
                buildPrompt(boardStyle, questionCount, candidates, pendingNotes),
                SYSTEM_INSTRUCTION,
                RESPONSE_SCHEMA);

        AiGatewayService.ParsedExecution<List<MiniMockExamQuestionResponse>> execution =
                aiGatewayService.executeAndParse(
                        currentUserId,
                        AiOperation.ANALYSIS,
                        "MINI_MOCK_EXAM",
                        aiRequest,
                        raw -> parseQuestions(raw.text(), boardStyle, questionCount, candidates));

        return new GenerateMiniMockExamAiResponse(
                execution.execution().usageLogId(),
                execution.execution().modelTier(),
                execution.execution().modelName(),
                boardStyle,
                execution.payload());
    }

    private static int statusRank(ReviewTopicRow row) {
        if (row.status() == ReviewStatus.CRITICAL) {
            return 0;
        }
        if (row.status() == ReviewStatus.ATTENTION) {
            return 1;
        }
        return 2;
    }

    private static List<TopicCandidate> collectCandidates(
            List<TopicErrorNoteRow> pendingNotes,
            List<ReviewTopicRow> priorityTopics) {
        Map<UUID, TopicCandidate> unique = new LinkedHashMap<>();
        for (TopicErrorNoteRow note : pendingNotes) {
            unique.putIfAbsent(
                    note.topicId(),
                    new TopicCandidate(note.topicId(), note.topicName(), note.subjectName()));
        }
        for (ReviewTopicRow row : priorityTopics) {
            unique.putIfAbsent(
                    row.topicId(),
                    new TopicCandidate(row.topicId(), row.topicName(), row.subjectName()));
        }
        return List.copyOf(unique.values());
    }

    private static String buildPrompt(
            MiniMockExamBoardStyle boardStyle,
            int questionCount,
            List<TopicCandidate> candidates,
            List<TopicErrorNoteRow> pendingNotes) {
        StringBuilder sb = new StringBuilder();
        sb.append("Estilo da banca: ")
                .append(boardStyle == MiniMockExamBoardStyle.CEBRASPE
                        ? "CEBRASPE (itens de Julgamento: Certo / Errado)"
                        : "Múltipla Escolha (FGV / FCC / banca geral com 4 ou 5 alternativas)")
                .append("\n");
        sb.append("Quantidade de questões inéditas a gerar: ").append(questionCount).append("\n\n");

        sb.append("Tópicos disponíveis (use o número em topicIndex):\n");
        for (int i = 0; i < candidates.size(); i++) {
            TopicCandidate candidate = candidates.get(i);
            sb.append(i + 1)
                    .append(". ")
                    .append(candidate.subjectName())
                    .append(" — ")
                    .append(candidate.topicName())
                    .append("\n");
        }

        if (!pendingNotes.isEmpty()) {
            sb.append("\nErros e dificuldades recentes do Caderno de Erros:\n");
            for (TopicErrorNoteRow note : pendingNotes) {
                sb.append("- [").append(note.subjectName()).append(" / ").append(note.topicName()).append("] ");
                sb.append(AiStructuredJsonSupport.sanitizeBounded(note.summary(), 240));
                if (note.details() != null && !note.details().isBlank()) {
                    sb.append(" (Obs: ")
                            .append(AiStructuredJsonSupport.sanitizeBounded(note.details(), 180))
                            .append(")");
                }
                sb.append("\n");
            }
        }

        return sb.toString();
    }

    private List<MiniMockExamQuestionResponse> parseQuestions(
            String rawJson,
            MiniMockExamBoardStyle boardStyle,
            int questionCount,
            List<TopicCandidate> candidates) {
        JsonNode root = AiStructuredJsonSupport.parseObject(objectMapper, rawJson, INVALID_AI_RESPONSE);
        JsonNode questionsNode = root.path("questions");
        if (!questionsNode.isArray()) {
            throw new BusinessRuleException(INVALID_AI_RESPONSE);
        }

        List<MiniMockExamQuestionResponse> parsed = new ArrayList<>();
        for (JsonNode entry : questionsNode) {
            if (!entry.isObject()) {
                continue;
            }
            String statement = AiStructuredJsonSupport.readOptionalBoundedText(
                    entry, "statement", MAX_STATEMENT_LENGTH);
            String explanation = AiStructuredJsonSupport.readOptionalBoundedText(
                    entry, "explanation", MAX_EXPLANATION_LENGTH);
            if (statement == null || explanation == null) {
                continue;
            }

            List<String> options;
            int correctIdx;
            if (boardStyle == MiniMockExamBoardStyle.CEBRASPE) {
                options = List.of("Certo", "Errado");
                int rawCorrect = entry.path("correctOptionIndex").asInt(-1);
                if (rawCorrect != 0 && rawCorrect != 1) {
                    continue;
                }
                correctIdx = rawCorrect;
            } else {
                List<String> rawOptions = AiStructuredJsonSupport.readBoundedStringList(
                        entry.path("options"), 5, MAX_OPTION_LENGTH);
                if (rawOptions.size() < 4) {
                    continue;
                }
                int rawCorrect = entry.path("correctOptionIndex").asInt(-1);
                if (rawCorrect < 0 || rawCorrect >= rawOptions.size()) {
                    continue;
                }
                options = rawOptions;
                correctIdx = rawCorrect;
            }

            int rawTopicIdx = entry.path("topicIndex").asInt(1);
            TopicCandidate matched = (rawTopicIdx >= 1 && rawTopicIdx <= candidates.size())
                    ? candidates.get(rawTopicIdx - 1)
                    : candidates.getFirst();

            String trapHighlight = AiStructuredJsonSupport.readOptionalBoundedText(
                    entry, "trapHighlight", MAX_TRAP_LENGTH);

            parsed.add(new MiniMockExamQuestionResponse(
                    matched.topicId(),
                    matched.topicName(),
                    matched.subjectName(),
                    statement,
                    options,
                    correctIdx,
                    explanation,
                    trapHighlight));

            if (parsed.size() >= questionCount) {
                break;
            }
        }

        if (parsed.isEmpty()) {
            throw new BusinessRuleException(INVALID_AI_RESPONSE);
        }
        return List.copyOf(parsed);
    }

    private record TopicCandidate(UUID topicId, String topicName, String subjectName) {}
}
