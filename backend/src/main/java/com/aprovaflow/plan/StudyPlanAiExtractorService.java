package com.aprovaflow.plan;

import com.aprovaflow.ai.AiGatewayService;
import com.aprovaflow.ai.AiGenerationRequest;
import com.aprovaflow.ai.AiOperation;
import com.aprovaflow.ai.AiStructuredJsonSupport;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.user.PlanLimitsPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class StudyPlanAiExtractorService {

    static final int MIN_SOURCE_CHARACTERS = PdfEditalTextExtractor.MIN_READABLE_CHARS;
    static final int MAX_SOURCE_CHARACTERS = 120_000;
    private static final int MAX_EXTRACTED_SUBJECTS = 50;
    private static final int MAX_EXTRACTED_TOPICS_PER_SUBJECT = 300;
    private static final List<String> SUBJECT_COLOR_PALETTE = List.of(
            "#2563EB",
            "#7C3AED",
            "#0EA5E9",
            "#10B981",
            "#DC2626",
            "#EA580C",
            "#F59E0B",
            "#6366F1");

    private static final String SYSTEM_INSTRUCTION = """
            Você é um especialista em organização de editais de concursos públicos brasileiros.
            Extraia EXCLUSIVAMENTE o conteúdo programático estruturado para estudos:
            1. Identifique cada matéria e seus respectivos tópicos estudáveis em ordem lógica do edital.
            2. Sugira um peso inteiro entre 1 (menor relevância), 2 (médio) e 3 (alta relevância na prova).
            3. Se identificável no texto, sugira nome do edital (até 150 caracteres), descrição curta (até 500 caracteres) e data provável da prova no formato YYYY-MM-DD.
            4. Ignore regras administrativas de inscrição, salários, calendários de inscrição e bibliografias extensas.
            5. Nunca invente matérias inexistentes; retorne estritamente no JSON especificado.
            """;

    private static final Map<String, Object> RESPONSE_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "suggestedPlanName", Map.of("type", "string"),
                    "suggestedDescription", Map.of("type", "string"),
                    "suggestedExamDate", Map.of("type", "string"),
                    "subjects", Map.of(
                            "type", "array",
                            "items", Map.of(
                                    "type", "object",
                                    "properties", Map.of(
                                            "name", Map.of("type", "string"),
                                            "suggestedWeight", Map.of("type", "integer"),
                                            "topics", Map.of(
                                                    "type", "array",
                                                    "items", Map.of("type", "string"))),
                                    "required", List.of("name", "suggestedWeight", "topics")))),
            "required", List.of("subjects"));

    private final StudyPlanRepository studyPlanRepository;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final AiGatewayService aiGatewayService;
    private final PdfEditalTextExtractor pdfExtractor;
    private final ObjectMapper objectMapper;

    public StudyPlanAiExtractorService(
            StudyPlanRepository studyPlanRepository,
            PlanLimitsPolicy planLimitsPolicy,
            AiGatewayService aiGatewayService,
            PdfEditalTextExtractor pdfExtractor,
            ObjectMapper objectMapper) {
        this.studyPlanRepository = studyPlanRepository;
        this.planLimitsPolicy = planLimitsPolicy;
        this.aiGatewayService = aiGatewayService;
        this.pdfExtractor = pdfExtractor;
        this.objectMapper = objectMapper;
    }

    public ExtractedStudyPlanResponse extractFromText(UUID currentUserId, String rawText) {
        ensurePlanCreationAvailable(currentUserId);
        String normalized = PdfEditalTextExtractor.normalizeExtractedText(rawText);
        return extractFromNormalizedSource(currentUserId, EditalExtractionSourceType.TEXT, normalized);
    }

    public ExtractedStudyPlanResponse extractFromPdf(UUID currentUserId, MultipartFile file) {
        ensurePlanCreationAvailable(currentUserId);
        String extractedText = pdfExtractor.extractText(file);
        return extractFromNormalizedSource(currentUserId, EditalExtractionSourceType.PDF, extractedText);
    }

    private ExtractedStudyPlanResponse extractFromNormalizedSource(
            UUID currentUserId,
            EditalExtractionSourceType sourceType,
            String normalizedSource) {
        validateSourceLength(normalizedSource);

        AiGenerationRequest aiRequest = new AiGenerationRequest(
                "Extraia matérias, tópicos e pesos sugeridos (1 a 3) do seguinte edital:\n\n" + normalizedSource,
                SYSTEM_INSTRUCTION,
                RESPONSE_SCHEMA);

        AiGatewayService.ParsedExecution<ParsedDraft> parsedExecution = aiGatewayService.executeAndParse(
                currentUserId,
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                aiRequest,
                result -> parseAndNormalizeDraft(result.text()));

        ParsedDraft draft = parsedExecution.payload();
        return new ExtractedStudyPlanResponse(
                parsedExecution.execution().usageLogId(),
                parsedExecution.execution().modelTier(),
                parsedExecution.execution().modelName(),
                sourceType,
                normalizedSource.length(),
                draft.suggestedPlanName(),
                draft.suggestedDescription(),
                draft.suggestedExamDate(),
                draft.subjects());
    }

    private void ensurePlanCreationAvailable(UUID currentUserId) {
        planLimitsPolicy.requirePlanCreationAllowed(
                currentUserId,
                studyPlanRepository.countByUserId(currentUserId));
    }

    private static void validateSourceLength(String normalizedSource) {
        if (normalizedSource.length() < MIN_SOURCE_CHARACTERS
                || PdfEditalTextExtractor.countNonWhitespace(normalizedSource) < MIN_SOURCE_CHARACTERS) {
            throw new BusinessRuleException(
                    "Informe ao menos " + MIN_SOURCE_CHARACTERS
                            + " caracteres legíveis do conteúdo programático para extrair o edital.");
        }
        if (normalizedSource.length() > MAX_SOURCE_CHARACTERS) {
            throw new BusinessRuleException(
                    "O conteúdo ultrapassa o limite de 120.000 caracteres. Cole apenas a seção de conteúdo programático do edital.");
        }
    }

    private ParsedDraft parseAndNormalizeDraft(String rawJson) {
        JsonNode root = AiStructuredJsonSupport.parseObject(
                objectMapper,
                rawJson,
                "A IA não retornou uma estrutura JSON válida de matérias. Tente colar apenas a seção de conteúdo programático.");

        String suggestedPlanName = AiStructuredJsonSupport.readOptionalBoundedText(
                root, "suggestedPlanName", StudyPlan.MAX_NAME_LENGTH);
        String suggestedDescription = AiStructuredJsonSupport.readOptionalBoundedText(
                root, "suggestedDescription", StudyPlan.MAX_DESCRIPTION_LENGTH);
        LocalDate suggestedExamDate = parseOptionalIsoDate(
                AiStructuredJsonSupport.readOptionalBoundedText(root, "suggestedExamDate", 32));

        JsonNode rawSubjects = root.path("subjects");
        if (!rawSubjects.isArray() || rawSubjects.isEmpty()) {
            throw new BusinessRuleException(
                    "Não foi possível identificar matérias e tópicos programáticos no conteúdo enviado.");
        }

        Map<String, SubjectDraftAccumulator> deduplicated = new LinkedHashMap<>();
        for (JsonNode subjectNode : rawSubjects) {
            String rawSubjectName = subjectNode.path("name").asText("");
            String boundedSubjectName = AiStructuredJsonSupport.sanitizeBounded(
                    rawSubjectName, Subject.MAX_NAME_LENGTH);
            if (boundedSubjectName == null) {
                continue;
            }
            String subjectKey = PlanTextNormalizer.comparisonKey(boundedSubjectName);
            if (subjectKey.isEmpty()) {
                continue;
            }

            int suggestedWeight = clampWeight(subjectNode.path("suggestedWeight").asInt(2));
            SubjectDraftAccumulator accumulator = deduplicated.get(subjectKey);
            if (accumulator == null) {
                if (deduplicated.size() >= MAX_EXTRACTED_SUBJECTS) {
                    continue;
                }
                accumulator = new SubjectDraftAccumulator(boundedSubjectName, suggestedWeight);
                deduplicated.put(subjectKey, accumulator);
            } else {
                accumulator.mergeWeight(suggestedWeight);
            }

            JsonNode rawTopics = subjectNode.path("topics");
            if (rawTopics.isArray()) {
                for (JsonNode topicNode : rawTopics) {
                    String boundedTopic = AiStructuredJsonSupport.sanitizeBounded(
                            topicNode.asText(""),
                            Topic.MAX_NAME_LENGTH);
                    if (boundedTopic != null) {
                        accumulator.addTopic(boundedTopic);
                    }
                }
            }
        }

        if (deduplicated.isEmpty()) {
            throw new BusinessRuleException(
                    "Não foi possível identificar matérias e tópicos programáticos no conteúdo enviado.");
        }

        List<ExtractedStudyPlanResponse.ExtractedSubjectDraft> subjects = new ArrayList<>(deduplicated.size());
        int index = 0;
        for (SubjectDraftAccumulator accumulator : deduplicated.values()) {
            String colorHex = SUBJECT_COLOR_PALETTE.get(index % SUBJECT_COLOR_PALETTE.size());
            subjects.add(new ExtractedStudyPlanResponse.ExtractedSubjectDraft(
                    accumulator.name,
                    colorHex,
                    accumulator.weight,
                    List.copyOf(accumulator.topicsByKey.values())));
            index++;
        }

        return new ParsedDraft(suggestedPlanName, suggestedDescription, suggestedExamDate, subjects);
    }

    private static LocalDate parseOptionalIsoDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static int clampWeight(int rawWeight) {
        return Math.max(Subject.MIN_WEIGHT, Math.min(Subject.MAX_WEIGHT, rawWeight));
    }

    private record ParsedDraft(
            String suggestedPlanName,
            String suggestedDescription,
            LocalDate suggestedExamDate,
            List<ExtractedStudyPlanResponse.ExtractedSubjectDraft> subjects) {}

    private static final class SubjectDraftAccumulator {
        private final String name;
        private int weight;
        private final Map<String, String> topicsByKey = new LinkedHashMap<>();
        private final Set<String> seenKeys = new LinkedHashSet<>();

        private SubjectDraftAccumulator(String name, int weight) {
            this.name = name;
            this.weight = weight;
        }

        private void mergeWeight(int candidateWeight) {
            if (candidateWeight > this.weight) {
                this.weight = candidateWeight;
            }
        }

        private void addTopic(String topicName) {
            if (topicsByKey.size() >= MAX_EXTRACTED_TOPICS_PER_SUBJECT) {
                return;
            }
            String topicKey = PlanTextNormalizer.comparisonKey(topicName);
            if (!topicKey.isEmpty() && seenKeys.add(topicKey)) {
                topicsByKey.put(topicKey, topicName);
            }
        }
    }
}
