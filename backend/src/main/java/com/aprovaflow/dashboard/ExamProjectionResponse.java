package com.aprovaflow.dashboard;

import java.time.LocalDate;

public record ExamProjectionResponse(
        LocalDate examDate,
        Long daysUntilExam,
        long totalTopicsCount,
        long completedTopicsCount,
        long pendingTopicsCount,
        long completionPercentage,
        Integer estimatedDaysToFinish,
        LocalDate projectedCompletionDate,
        Integer requiredMinutesPerWeek,
        String paceStatus) {}
