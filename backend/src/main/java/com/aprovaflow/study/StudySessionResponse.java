package com.aprovaflow.study;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record StudySessionResponse(
        UUID id,
        UUID topicId,
        String topicName,
        UUID subjectId,
        String subjectName,
        String subjectColorHex,
        UUID planId,
        String planName,
        StudyType studyType,
        int durationSeconds,
        int questionsAttempted,
        int questionsCorrect,
        BigDecimal accuracyRate,
        Instant startedAt,
        Instant finishedAt,
        Instant createdAt) {

    public StudySessionResponse(
            UUID id,
            UUID topicId,
            String topicName,
            UUID subjectId,
            String subjectName,
            String subjectColorHex,
            UUID planId,
            String planName,
            StudyType studyType,
            int durationSeconds,
            int questionsAttempted,
            int questionsCorrect,
            Instant startedAt,
            Instant finishedAt,
            Instant createdAt) {
        this(
                id,
                topicId,
                topicName,
                subjectId,
                subjectName,
                subjectColorHex,
                planId,
                planName,
                studyType,
                durationSeconds,
                questionsAttempted,
                questionsCorrect,
                StudySession.calculateAccuracyRate(questionsAttempted, questionsCorrect),
                startedAt,
                finishedAt,
                createdAt);
    }

    public static StudySessionResponse from(StudySession session) {
        return new StudySessionResponse(
                session.getId(),
                session.getTopicId(),
                null,
                null,
                null,
                null,
                null,
                null,
                session.getStudyType(),
                session.getDurationSeconds(),
                session.getQuestionsAttempted(),
                session.getQuestionsCorrect(),
                session.accuracyRate(),
                session.getStartedAt(),
                session.getFinishedAt(),
                session.getCreatedAt());
    }
}
