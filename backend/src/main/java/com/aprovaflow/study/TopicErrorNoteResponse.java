package com.aprovaflow.study;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

public record TopicErrorNoteResponse(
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
        Instant lastReviewedAt,
        boolean dueToday) {

    public static TopicErrorNoteResponse from(TopicErrorNote note) {
        return from(note, LocalDate.now(ZoneOffset.UTC));
    }

    public static TopicErrorNoteResponse from(TopicErrorNote note, LocalDate todayUtc) {
        return new TopicErrorNoteResponse(
                note.getId(),
                note.getTopicId(),
                null,
                null,
                null,
                null,
                note.getSummary(),
                note.getDetails(),
                note.getQuestionUrl(),
                note.isResolved(),
                note.getResolvedAt(),
                note.getCreatedAt(),
                note.getUpdatedAt(),
                note.getCardType(),
                note.getAnswer(),
                note.getEaseFactor(),
                note.getIntervalDays(),
                note.getRepetitions(),
                note.getLapses(),
                note.getNextReviewDate(),
                note.getLastReviewedAt(),
                note.isDueOn(todayUtc));
    }

    public static TopicErrorNoteResponse fromRow(TopicErrorNoteRow row, LocalDate todayUtc) {
        return new TopicErrorNoteResponse(
                row.id(),
                row.topicId(),
                row.topicName(),
                row.subjectId(),
                row.subjectName(),
                row.subjectColorHex(),
                row.summary(),
                row.details(),
                row.questionUrl(),
                row.resolved(),
                row.resolvedAt(),
                row.createdAt(),
                row.updatedAt(),
                row.cardType(),
                row.answer(),
                row.easeFactor(),
                row.intervalDays(),
                row.repetitions(),
                row.lapses(),
                row.nextReviewDate(),
                row.lastReviewedAt(),
                row.isDueOn(todayUtc));
    }
}
