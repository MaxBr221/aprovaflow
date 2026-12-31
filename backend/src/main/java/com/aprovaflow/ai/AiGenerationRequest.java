package com.aprovaflow.ai;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record AiGenerationRequest(
        String prompt,
        String systemInstruction,
        Map<String, Object> responseSchema) {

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
    }
}
