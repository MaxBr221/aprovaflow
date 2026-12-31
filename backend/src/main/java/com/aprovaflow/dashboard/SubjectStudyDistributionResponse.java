package com.aprovaflow.dashboard;

import java.math.BigDecimal;
import java.util.UUID;

public record SubjectStudyDistributionResponse(
        UUID subjectId,
        String subjectName,
        String subjectColorHex,
        long totalDurationSeconds,
        int totalMinutes,
        BigDecimal hours,
        BigDecimal percentage,
        long sessionCount,
        long questionsAttempted,
        long questionsCorrect,
        BigDecimal accuracyRate) {}
