package com.aprovaflow.dashboard;

import java.math.BigDecimal;
import java.util.UUID;

public record TopicStudyDistributionResponse(
        UUID topicId,
        String topicName,
        UUID subjectId,
        String subjectName,
        long totalDurationSeconds,
        int totalMinutes,
        BigDecimal hours,
        BigDecimal percentage,
        long sessionCount,
        long questionsAttempted,
        long questionsCorrect,
        BigDecimal accuracyRate) {}
