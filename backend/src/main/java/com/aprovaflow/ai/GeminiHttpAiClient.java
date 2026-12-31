package com.aprovaflow.ai;

import com.aprovaflow.common.exception.ServiceUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Adaptador HTTP para a Gemini Interactions API v1beta com modo fail-closed.
 */
public class GeminiHttpAiClient implements AiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiHttpAiClient.class);
    private static final String INTERACTIONS_PATH = "/v1beta/interactions";
    private static final String API_KEY_HEADER = "x-goog-api-key";
    private static final String API_REVISION_HEADER = "Api-Revision";

    private final RestClient restClient;
    private final AiProperties properties;
    private final ObjectMapper objectMapper;

    public GeminiHttpAiClient(RestClient restClient, AiProperties properties, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean isConfigured() {
        return properties.enabled() && properties.hasApiKey();
    }

    @Override
    public AiGenerationResult generate(String modelName, AiGenerationRequest request) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException(
                    "Os recursos de IA estão desativados ou sem chave configurada no momento.");
        }
        if (modelName == null || modelName.isBlank()) {
            throw new IllegalArgumentException("modelName é obrigatório.");
        }

        try {
            return generateSingleModel(modelName, request);
        } catch (TransientProviderException ex) {
            if (properties.hasFallbackModel() && !modelName.equals(properties.fallbackModel())) {
                log.warn(
                        "Modelo {} indisponível temporariamente ({}); tentando fallback para {}",
                        modelName,
                        ex.reason,
                        properties.fallbackModel());
                try {
                    return generateSingleModel(properties.fallbackModel(), request);
                } catch (TransientProviderException fallbackEx) {
                    throw fallbackEx.serviceException;
                }
            }
            throw ex.serviceException;
        }
    }

    private AiGenerationResult generateSingleModel(String modelName, AiGenerationRequest request) {
        Map<String, Object> payload = buildPayload(modelName, request);
        String rawResponse;
        try {
            rawResponse = restClient.post()
                    .uri(INTERACTIONS_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(API_KEY_HEADER, properties.apiKey())
                    .header(API_REVISION_HEADER, properties.apiRevision())
                    .body(payload)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            String safeBody = sanitizeLogSnippet(ex.getResponseBodyAsString());
            log.warn(
                    "Gemini Interactions API retornou HTTP {} para o modelo {}{}",
                    status,
                    modelName,
                    safeBody.isEmpty() ? "" : ": " + safeBody);
            ServiceUnavailableException wrapped = new ServiceUnavailableException(
                    "Falha temporária ao consultar o provedor de IA (HTTP " + status
                            + "). Sua cota mensal não foi consumida.");
            if (status == 429 || status == 503 || status == 502 || status == 504) {
                throw new TransientProviderException("HTTP " + status, wrapped);
            }
            throw wrapped;
        } catch (RestClientException ex) {
            String safeCause = sanitizeLogSnippet(ex.getMostSpecificCause().getMessage());
            log.warn(
                    "Falha de transporte ao consultar Gemini Interactions API ({}){}",
                    ex.getClass().getSimpleName(),
                    safeCause.isEmpty() ? "" : ": " + safeCause);
            ServiceUnavailableException wrapped = new ServiceUnavailableException(
                    "Não foi possível conectar ao provedor de IA no momento. Sua cota mensal não foi consumida.");
            throw new TransientProviderException(ex.getClass().getSimpleName(), wrapped);
        }

        return parseResponse(rawResponse);
    }

    private String sanitizeLogSnippet(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String sanitized = properties.redactSecret(raw).replaceAll("\\s+", " ").trim();
        return sanitized.length() > 240 ? sanitized.substring(0, 240) + "..." : sanitized;
    }

    private static final class TransientProviderException extends RuntimeException {
        private final String reason;
        private final ServiceUnavailableException serviceException;

        private TransientProviderException(String reason, ServiceUnavailableException serviceException) {
            super(serviceException.getMessage(), serviceException);
            this.reason = reason;
            this.serviceException = serviceException;
        }
    }

    private Map<String, Object> buildPayload(String modelName, AiGenerationRequest request) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", modelName);
        if (request.hasImage()) {
            payload.put("input", List.of(
                    Map.of("type", "text", "text", request.prompt()),
                    Map.of(
                            "type", "image",
                            "data", request.imageBase64(),
                            "mime_type", request.imageMimeType())));
        } else {
            payload.put("input", request.prompt());
        }
        payload.put("store", false);
        if (request.systemInstruction() != null) {
            payload.put("system_instruction", request.systemInstruction());
        }
        if (!request.responseSchema().isEmpty()) {
            Map<String, Object> responseFormat = new LinkedHashMap<>();
            responseFormat.put("type", "text");
            responseFormat.put("mime_type", MediaType.APPLICATION_JSON_VALUE);
            responseFormat.put("schema", request.responseSchema());
            payload.put("response_format", responseFormat);
        }
        return payload;
    }

    private AiGenerationResult parseResponse(String rawResponse) {
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new ServiceUnavailableException(
                    "A resposta do provedor de IA veio vazia. Sua cota mensal não foi consumida.");
        }
        try {
            JsonNode root = objectMapper.readTree(rawResponse);
            String interactionStatus = root.path("status").asText("");
            if ("failed".equalsIgnoreCase(interactionStatus)
                    || "cancelled".equalsIgnoreCase(interactionStatus)
                    || root.hasNonNull("error")) {
                log.warn("Gemini Interactions API encerrou com status='{}' ou erro", interactionStatus);
                throw new ServiceUnavailableException(
                        "O provedor de IA não concluiu a resposta com sucesso. Sua cota mensal não foi consumida.");
            }
            String text = extractOutputText(root);
            if (text.isBlank()) {
                throw new ServiceUnavailableException(
                        "O provedor de IA não retornou conteúdo textual aproveitável. Sua cota mensal não foi consumida.");
            }
            JsonNode usage = root.path("usage");
            Integer inputTokens = readNullableInt(usage, "total_input_tokens");
            Integer outputTokens = readNullableInt(usage, "total_output_tokens");
            Integer totalTokens = readNullableInt(usage, "total_tokens");
            if (totalTokens == null && inputTokens != null && outputTokens != null) {
                totalTokens = inputTokens + outputTokens;
            }
            return new AiGenerationResult(text, inputTokens, outputTokens, totalTokens);
        } catch (IOException ex) {
            log.warn("Resposta JSON inesperada do provedor de IA ({})", ex.getClass().getSimpleName());
            throw new ServiceUnavailableException(
                    "Não foi possível interpretar a resposta do provedor de IA. Sua cota mensal não foi consumida.");
        }
    }

    private static String extractOutputText(JsonNode root) {
        StringBuilder builder = new StringBuilder();
        JsonNode steps = root.path("steps");
        if (!steps.isArray()) {
            return "";
        }
        for (JsonNode step : steps) {
            if (!"model_output".equals(step.path("type").asText())) {
                continue;
            }
            JsonNode content = step.path("content");
            if (!content.isArray()) {
                continue;
            }
            for (JsonNode item : content) {
                if ("text".equals(item.path("type").asText())) {
                    String chunk = item.path("text").asText("");
                    if (!chunk.isEmpty()) {
                        builder.append(chunk);
                    }
                }
            }
        }
        return builder.toString();
    }

    private static Integer readNullableInt(JsonNode parent, String field) {
        JsonNode node = parent.path(field);
        return node.isNumber() ? node.asInt() : null;
    }
}
