package com.aprovaflow.mockexam;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record MockExamOverviewResponse(
        UUID planId,
        String planName,
        LocalDate planExamDate,
        Long daysUntilExam,
        int totalMockExams,
        BigDecimal latestNetScore,
        BigDecimal bestNetScore,
        BigDecimal averageNetPercentage,
        BigDecimal scoreDeltaSinceFirst,
        List<MockExamResponse> items) {}
