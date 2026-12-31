package com.aprovaflow.study;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TopicErrorNoteRow(
        UUID id,
        UUID topicId,
        String topicName,
        UUID subjectId,
        String subjectName,
        String subjectColorHex,
        String summary,
        String details,
        String questionUrl,
        boolean resolved,
        Instant resolvedAt,
        Instant createdAt,
        Instant updatedAt,
        FlashcardType cardType,
        String answer,
        BigDecimal easeFactor,
        int intervalDays,
        int repetitions,
        int lapses,
        LocalDate nextReviewDate,
        Instant lastReviewedAt) {

    public TopicErrorNoteRow(
            UUID id,
            UUID topicId,
            String topicName,
            UUID subjectId,
            String subjectName,
            String subjectColorHex,
            String summary,
            String details,
            String questionUrl,
            boolean resolved,
            Instant resolvedAt,
            Instant createdAt,
            Instant updatedAt) {
        this(
                id,
                topicId,
                topicName,
                subjectId,
                subjectName,
                subjectColorHex,
                summary,
                details,
                questionUrl,
                resolved,
                resolvedAt,
                createdAt,
                updatedAt,
                FlashcardType.BASIC,
                null,
                FlashcardSm2Scheduler.INITIAL_EASE_FACTOR,
                0,
                0,
                0,
                null,
                null);
    }

    public boolean isDueOn(LocalDate dateUtc) {
        return !resolved && (nextReviewDate == null || !nextReviewDate.isAfter(dateUtc));
    }
}
