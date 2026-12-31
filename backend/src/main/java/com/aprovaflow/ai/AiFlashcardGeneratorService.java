package com.aprovaflow.ai;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.plan.Subject;
import com.aprovaflow.plan.SubjectRepository;
import com.aprovaflow.plan.Topic;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.study.FlashcardType;
import com.aprovaflow.study.TopicErrorNote;
import com.aprovaflow.user.PlanLimitsPolicy;
import com.aprovaflow.user.PlanType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class AiFlashcardGeneratorService {

    private static final int MIN_SOURCE_LENGTH = 15;
    private static final int MAX_SOURCE_LENGTH = 6000;
    private static final int MIN_IMAGE_BYTES = 16;
    private static final int MAX_IMAGE_BYTES = 4 * 1024 * 1024;
    private static final int DEFAULT_MAX_CARDS = 5;
    private static final int MAX_ALLOWED_CARDS = 8;
    private static final Pattern CLOZE_PATTERN = Pattern.compile("\\{\\{[^{}]+\\}\\}");

    private static final String TOPIC_NOT_FOUND = "Tópico não encontrado.";
    private static final String INVALID_AI_RESPONSE =
            "A IA não retornou flashcards válidos neste formato. Sua cota mensal não foi consumida.";

    private static final String SYSTEM_INSTRUCTION = """
            Você é um especialista em concursos públicos brasileiros e repetição espaçada estilo Anki.
            Transforme o texto e/ou imagem (print ou foto de questão/anotação) enviados pelo estudante em flashcards de alta retenção (focados em pegadinhas de banca, prazos, exceções e regras cobradas em prova).
            Regras para cada item em `cards`:
            - `summary`: pergunta direta ou afirmação de frente (máximo 600 caracteres). Para formato `CLOZE`, marque exatamente os termos-chave a ocultar com chaves duplas, ex.: `O prazo do mandado de segurança é de {{120 dias}}.`.
            - `answer`: gabarito objetivo e curto (máximo 500 caracteres).
            - `details`: explicação concisa ou artigo/súmula que fundamenta a resposta (máximo 2000 caracteres).
            - `cardType`: `BASIC` ou `CLOZE`, respeitando estritamente o formato permitido no prompt.
            Retorne apenas JSON seguindo o schema, em português do Brasil.
            """;

    private static final Map<String, Object> RESPONSE_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "cards", Map.of(
                            "type", "array",
                            "items", Map.of(
                                    "type", "object",
                                    "properties", Map.of(
                                            "summary", Map.of("type", "string"),
                                            "answer", Map.of("type", "string"),
                                            "details", Map.of("type", "string"),
                                            "cardType", Map.of(
                                                    "type", "string",
                                                    "enum", List.of("BASIC", "CLOZE"))),
                                    "required", List.of("summary", "answer", "details", "cardType")))),
            "required", List.of("cards"));

    private final TopicRepository topicRepository;
    private final SubjectRepository subjectRepository;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final AiGatewayService aiGatewayService;
    private final ObjectMapper objectMapper;

    public AiFlashcardGeneratorService(
            TopicRepository topicRepository,
            SubjectRepository subjectRepository,
            PlanLimitsPolicy planLimitsPolicy,
            AiGatewayService aiGatewayService,
            ObjectMapper objectMapper) {
        this.topicRepository = topicRepository;
        this.subjectRepository = subjectRepository;
        this.planLimitsPolicy = planLimitsPolicy;
        this.aiGatewayService = aiGatewayService;
        this.objectMapper = objectMapper;
    }

    public GenerateFlashcardsAiResponse generate(
            UUID currentUserId,
            GenerateFlashcardsAiRequest request) {
        if (request == null) {
            throw new BusinessRuleException("Cole o texto base ou envie uma imagem para gerar os flashcards.");
        }
        String trimmedSource = request.sourceText() == null ? "" : request.sourceText().trim();
        if (trimmedSource.length() > MAX_SOURCE_LENGTH) {
            trimmedSource = trimmedSource.substring(0, MAX_SOURCE_LENGTH);
        }

        boolean hasImage = request.imageBase64() != null && !request.imageBase64().isBlank();
        String validatedImageBase64 = null;
        String validatedMimeType = null;
        if (hasImage) {
            planLimitsPolicy.requireMultimodalFlashcardsAllowed(currentUserId);
            ValidatedImage image = validateImage(request.imageBase64(), request.imageMimeType());
            validatedImageBase64 = image.base64();
            validatedMimeType = image.mimeType();
        } else if (trimmedSource.length() < MIN_SOURCE_LENGTH) {
            throw new BusinessRuleException(
                    trimmedSource.isEmpty()
                            ? "Cole o texto base ou envie um print/foto da questão para gerar os flashcards."
                            : "O texto base deve ter pelo menos " + MIN_SOURCE_LENGTH + " caracteres.");
        }

        String topicName = null;
        String subjectName = null;
        if (request.topicId() != null) {
            Topic topic = UserOwnedResources.requireOwned(
                    topicRepository.findByIdAndUserId(request.topicId(), currentUserId),
                    TOPIC_NOT_FOUND);
            topicName = topic.getName();
            subjectName = subjectRepository
                    .findByIdAndUserId(topic.getSubjectId(), currentUserId)
                    .map(Subject::getName)
                    .orElse(null);
        }

        planLimitsPolicy.requireErrorNoteCardTypeAllowed(currentUserId, request.preferredType());

        boolean isPro = planLimitsPolicy.resolvePlanType(currentUserId) == PlanType.PRO;
        boolean allowCloze = isPro
                && (request.preferredType() == null || request.preferredType() == FlashcardType.CLOZE);

        int maxCards = request.maxCards() == null
                ? DEFAULT_MAX_CARDS
                : Math.min(MAX_ALLOWED_CARDS, Math.max(1, request.maxCards()));

        AiGenerationRequest aiRequest = new AiGenerationRequest(
                buildPrompt(
                        trimmedSource,
                        hasImage,
                        subjectName,
                        topicName,
                        request.preferredType(),
                        allowCloze,
                        maxCards),
                SYSTEM_INSTRUCTION,
                RESPONSE_SCHEMA,
                validatedImageBase64,
                validatedMimeType);

        AiGatewayService.ParsedExecution<List<GeneratedFlashcardDraftResponse>> execution =
                aiGatewayService.executeAndParse(
                        currentUserId,
                        AiOperation.ANALYSIS,
                        "FLASHCARD_GENERATION",
                        aiRequest,
                        raw -> parseCards(raw.text(), allowCloze, maxCards));

        return new GenerateFlashcardsAiResponse(
                execution.execution().usageLogId(),
                execution.execution().modelTier(),
                execution.execution().modelName(),
                execution.payload());
    }

    private static ValidatedImage validateImage(String rawBase64, String rawMimeType) {
        if (rawMimeType == null || rawMimeType.isBlank()) {
            throw new BusinessRuleException("Informe o formato (MIME type) da imagem enviada.");
        }
        String normalizedMime = rawMimeType.trim().toLowerCase(Locale.ROOT);
        if ("image/jpg".equals(normalizedMime)) {
            normalizedMime = "image/jpeg";
        }
        if (!AiGenerationRequest.SUPPORTED_IMAGE_MIME_TYPES.contains(normalizedMime)) {
            throw new BusinessRuleException("Envie apenas imagens PNG, JPEG ou WEBP.");
        }
        String cleanBase64 = rawBase64.trim();
        int dataUriIdx = cleanBase64.indexOf(";base64,");
        if (cleanBase64.startsWith("data:") && dataUriIdx >= 0) {
            cleanBase64 = cleanBase64.substring(dataUriIdx + 8).trim();
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(cleanBase64);
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("A imagem enviada não é um base64 válido.");
        }
        if (decoded.length < MIN_IMAGE_BYTES) {
            throw new BusinessRuleException("A imagem enviada está vazia ou inválida.");
        }
        if (decoded.length > MAX_IMAGE_BYTES) {
            throw new BusinessRuleException("A imagem deve ter no máximo 4 MB.");
        }
        return new ValidatedImage(cleanBase64, normalizedMime);
    }

    private record ValidatedImage(String base64, String mimeType) {}

    private static String buildPrompt(
            String sourceText,
            boolean hasImage,
            String subjectName,
            String topicName,
            FlashcardType preferredType,
            boolean allowCloze,
            int maxCards) {
        String contextLine = topicName != null
                ? "Matéria: %s | Tópico: %s".formatted(subjectName != null ? subjectName : "Geral", topicName)
                : "Contexto: Estudo geral para concurso";

        String formatInstruction = !allowCloze || preferredType == FlashcardType.BASIC
                ? "Gere APENAS cards do tipo BASIC (Pergunta/Resposta)."
                : preferredType == FlashcardType.CLOZE
                        ? "Gere APENAS cards do tipo CLOZE usando {{termo}} para ocultar termos/prazos/regras-chave."
                        : "Combine cards BASIC (Pergunta/Resposta) e CLOZE ({{lacuna}} para prazos e regras literais) conforme ficar mais didático.";

        StringBuilder prompt = new StringBuilder()
                .append(contextLine).append("\n")
                .append("Quantidade máxima de flashcards: ").append(maxCards).append("\n")
                .append("Formato exigido: ").append(formatInstruction).append("\n");

        if (hasImage) {
            prompt.append("\nAnalise cuidadosamente a imagem anexada (print/foto de questão, comentário ou resumo de concurso) e extraia os flashcards essenciais.\n");
        }
        if (!sourceText.isEmpty()) {
            prompt.append("\n")
                    .append(hasImage ? "Observação / texto complementar do estudante:\n" : "Texto do estudante:\n")
                    .append(sourceText)
                    .append("\n");
        }
        return prompt.toString();
    }

    private List<GeneratedFlashcardDraftResponse> parseCards(
            String rawJson,
            boolean allowCloze,
            int maxCards) {
        JsonNode root = AiStructuredJsonSupport.parseObject(objectMapper, rawJson, INVALID_AI_RESPONSE);
        JsonNode cardsNode = root.path("cards");
        if (!cardsNode.isArray()) {
            throw new BusinessRuleException(INVALID_AI_RESPONSE);
        }

        List<GeneratedFlashcardDraftResponse> parsed = new ArrayList<>();
        for (JsonNode entry : cardsNode) {
            if (!entry.isObject()) {
                continue;
            }
            String summary = AiStructuredJsonSupport.readOptionalBoundedText(
                    entry, "summary", TopicErrorNote.MAX_SUMMARY_LENGTH);
            if (summary == null) {
                continue;
            }

            String answer = AiStructuredJsonSupport.readOptionalBoundedText(
                    entry, "answer", TopicErrorNote.MAX_ANSWER_LENGTH);
            String details = AiStructuredJsonSupport.readOptionalBoundedText(
                    entry, "details", TopicErrorNote.MAX_DETAILS_LENGTH);
            String rawType = AiStructuredJsonSupport.readOptionalBoundedText(entry, "cardType", 20);
            boolean wantsCloze = rawType != null && "CLOZE".equals(rawType.toUpperCase(Locale.ROOT));

            FlashcardType resolvedType;
            String normalizedSummary = summary;
            if (allowCloze && wantsCloze && CLOZE_PATTERN.matcher(summary).find()) {
                resolvedType = FlashcardType.CLOZE;
            } else {
                resolvedType = FlashcardType.BASIC;
                if (!allowCloze) {
                    normalizedSummary = summary.replace("{{", "").replace("}}", "");
                }
            }

            parsed.add(new GeneratedFlashcardDraftResponse(
                    normalizedSummary,
                    answer,
                    details,
                    resolvedType));

            if (parsed.size() >= maxCards) {
                break;
            }
        }

        if (parsed.isEmpty()) {
            throw new BusinessRuleException(INVALID_AI_RESPONSE);
        }
        return List.copyOf(parsed);
    }
}
