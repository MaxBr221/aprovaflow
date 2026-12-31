package com.aprovaflow.plan;

import com.aprovaflow.ai.AiModelTier;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ExtractedStudyPlanResponse(
        UUID usageLogId,
        AiModelTier modelTier,
        String modelName,
        EditalExtractionSourceType sourceType,
        int extractedCharacters,
        String suggestedPlanName,
        String suggestedDescription,
        LocalDate suggestedExamDate,
        List<ExtractedSubjectDraft> subjects) {

    public record ExtractedSubjectDraft(
            String name,
            String colorHex,
            int weight,
            List<String> topics) {}
}
