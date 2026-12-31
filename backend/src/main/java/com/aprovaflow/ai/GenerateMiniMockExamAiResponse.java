package com.aprovaflow.ai;

import java.util.List;
import java.util.UUID;

public record GenerateMiniMockExamAiResponse(
        UUID usageLogId,
        AiModelTier modelTier,
        String modelName,
        MiniMockExamBoardStyle boardStyle,
        List<MiniMockExamQuestionResponse> questions) {}
