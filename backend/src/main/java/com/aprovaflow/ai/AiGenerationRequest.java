package com.aprovaflow.ai;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public record AiGenerationRequest(
        String prompt,
        String systemInstruction,
        Map<String, Object> responseSchema,
        String imageBase64,
        String imageMimeType) {

    public static final Set<String> SUPPORTED_IMAGE_MIME_TYPES = Set.of(
            "image/png",
            "image/jpeg",
            "image/webp");

    public AiGenerationRequest(
            String prompt,
            String systemInstruction,
            Map<String, Object> responseSchema) {
        this(prompt, systemInstruction, responseSchema, null, null);
    }

    public AiGenerationRequest {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("prompt é obrigatório.");
        }
        systemInstruction = (systemInstruction == null || systemInstruction.isBlank())
                ? null
                : systemInstruction;
        responseSchema = (responseSchema == null || responseSchema.isEmpty())
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(responseSchema));

        boolean hasBase64 = imageBase64 != null && !imageBase64.isBlank();
        boolean hasMime = imageMimeType != null && !imageMimeType.isBlank();
        if (hasBase64 != hasMime) {
            throw new IllegalArgumentException("imageBase64 e imageMimeType devem ser informados juntos.");
        }
        if (hasBase64) {
            String normalizedMime = imageMimeType.trim().toLowerCase(Locale.ROOT);
            if ("image/jpg".equals(normalizedMime)) {
                normalizedMime = "image/jpeg";
            }
            if (!SUPPORTED_IMAGE_MIME_TYPES.contains(normalizedMime)) {
                throw new IllegalArgumentException("Formato de imagem não suportado: " + imageMimeType);
            }
            imageBase64 = imageBase64.trim();
            imageMimeType = normalizedMime;
        } else {
            imageBase64 = null;
            imageMimeType = null;
        }
    }

    public boolean hasImage() {
        return imageBase64 != null && !imageBase64.isBlank();
    }
}
