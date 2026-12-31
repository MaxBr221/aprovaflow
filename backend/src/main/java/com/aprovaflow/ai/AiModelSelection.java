package com.aprovaflow.ai;

import java.util.Objects;

public record AiModelSelection(AiModelTier tier, String modelName) {

    public AiModelSelection {
        Objects.requireNonNull(tier, "tier é obrigatório.");
        if (modelName == null || modelName.isBlank()) {
            throw new IllegalArgumentException("modelName é obrigatório.");
        }
    }
}
