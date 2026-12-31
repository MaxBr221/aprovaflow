package com.aprovaflow.dashboard;

import com.aprovaflow.study.StudyType;
import java.math.BigDecimal;

public record StudyTypeDistributionResponse(
        StudyType studyType,
        String label,
        long totalDurationSeconds,
        int totalMinutes,
        BigDecimal hours,
        BigDecimal percentage,
        long sessionCount,
        long questionsAttempted,
        long questionsCorrect,
        BigDecimal accuracyRate) {}
