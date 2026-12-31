package com.aprovaflow.ai;

import com.aprovaflow.dashboard.AnalyticsRange;
import com.aprovaflow.study.FatigueLevel;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record TacticalPlanResponse(
        UUID usageLogId,
        AiModelTier modelTier,
        String modelName,
        AnalyticsRange range,
        String headline,
        String summary,
        List<SubjectPriorityAction> priorities,
        List<String> weeklyActions,
        String fatigueGuidance,
        MetricsSnapshot metricsSnapshot) {

    public record SubjectPriorityAction(
            String subjectName,
            String action,
            String reason,
            int suggestedHoursPercentage) {}

    public record MetricsSnapshot(
            BigDecimal totalHours,
            BigDecimal averageQuestionsPerHour,
            int criticalTopicsCount,
            int dueReviewsCount,
            FatigueLevel fatigueLevel,
            String activePlanName,
            Long daysUntilExam,
            BigDecimal latestMockExamNetPercentage) {}
}
