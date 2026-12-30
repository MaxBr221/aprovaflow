package com.aprovaflow.study;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ReviewScheduleSummary(
        UUID id,
        UUID topicId,
        BigDecimal accuracyRate,
        ReviewStatus status,
        Instant lastStudiedAt,
        LocalDate nextReviewDate) {

    public static ReviewScheduleSummary from(ReviewSchedule schedule) {
        return new ReviewScheduleSummary(
                schedule.getId(),
                schedule.getTopicId(),
                schedule.getAccuracyRate(),
                schedule.getStatus(),
                schedule.getLastStudiedAt(),
                schedule.getNextReviewDate());
    }
}
