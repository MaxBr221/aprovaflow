package com.aprovaflow.ai;

import com.aprovaflow.user.PlanType;
import java.time.Instant;

public record AiQuotaResponse(
        PlanType planType,
        boolean emailVerified,
        boolean aiConfigured,
        String usageMonth,
        Instant resetsAt,
        AiModelTier modelTier,
        String modelName,
        OperationQuota editalExtraction,
        OperationQuota analysis) {

    public record OperationQuota(long used, int limit, int remaining) {}
}
