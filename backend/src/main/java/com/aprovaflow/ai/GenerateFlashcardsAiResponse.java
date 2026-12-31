package com.aprovaflow.ai;

import java.util.List;
import java.util.UUID;

public record GenerateFlashcardsAiResponse(
        UUID usageLogId,
        AiModelTier modelTier,
        String modelName,
        List<GeneratedFlashcardDraftResponse> cards) {}
