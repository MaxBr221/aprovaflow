package com.aprovaflow.dashboard;

import java.util.UUID;

public record DashboardTodayResponse(
        boolean hasActivePlan,
        UUID activePlanId,
        String activePlanName,
        NextCycleTopicResponse nextTopic,
        long dueReviewsCount,
        int weeklyStudiedMinutes,
        int weeklyGoalMinutes,
        int currentStreakDays,
        ExamProjectionResponse examProjection) {}
