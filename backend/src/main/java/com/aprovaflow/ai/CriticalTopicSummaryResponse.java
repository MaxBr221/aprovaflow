package com.aprovaflow.ai;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CriticalTopicSummaryResponse(
        UUID usageLogId,
        AiModelTier modelTier,
        String modelName,
        UUID topicId,
        String topicName,
        String subjectName,
        BigDecimal accuracyRate,
        long totalQuestionsAttempted,
        String diagnosis,
        List<String> reviewChecklist,
        List<String> memoryTraps,
        String practiceFocus) {}
