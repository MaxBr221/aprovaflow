package com.aprovaflow.user;

import java.util.List;

public record PlanEntitlementsResponse(
        PlanType planType,
        Integer maxPlans,
        long currentPlansCount,
        boolean canCreateMorePlans,
        Integer sessionHistoryDays,
        List<String> allowedAnalyticsRanges) {}
