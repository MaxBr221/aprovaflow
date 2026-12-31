package com.aprovaflow.ai;

import com.aprovaflow.user.PlanType;
import java.util.UUID;

public record AiExecutionResult(
        UUID usageLogId,
        PlanType planType,
        AiModelSelection model,
        String usageMonth,
        AiGenerationResult generation) {

    public AiModelTier modelTier() {
        return model.tier();
    }

    public String modelName() {
        return model.modelName();
    }
}
