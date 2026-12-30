package com.aprovaflow.study;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ReviewTopicRow(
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
        long totalQuestionsCorrect) {}
