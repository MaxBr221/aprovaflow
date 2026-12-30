package com.aprovaflow.study;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ReviewItemResponse(
        UUID id,
        UUID topicId,
        String topicName,
        String externalQuestionsUrl,
        UUID subjectId,
        String subjectName,
        String subjectColorHex,
        UUID planId,
        String planName,
        BigDecimal accuracyRate,
        ReviewStatus status,
        Instant lastStudiedAt,
        LocalDate nextReviewDate,
        long totalQuestionsAttempted,
        long totalQuestionsCorrect,
        boolean dueToday,
        boolean overdue) {

    public static ReviewItemResponse from(ReviewTopicRow row, LocalDate todayUtc) {
        boolean overdue = row.nextReviewDate().isBefore(todayUtc);
        boolean dueToday = !row.nextReviewDate().isAfter(todayUtc);
        return new ReviewItemResponse(
                row.id(),
                row.topicId(),
                row.topicName(),
                row.externalQuestionsUrl(),
                row.subjectId(),
                row.subjectName(),
                row.subjectColorHex(),
                row.planId(),
                row.planName(),
                row.accuracyRate(),
                row.status(),
                row.lastStudiedAt(),
                row.nextReviewDate(),
                row.totalQuestionsAttempted(),
                row.totalQuestionsCorrect(),
                dueToday,
                overdue);
    }
}
