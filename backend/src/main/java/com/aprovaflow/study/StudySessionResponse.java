package com.aprovaflow.study;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record StudySessionResponse(
        UUID id,
        UUID topicId,
        StudyType studyType,
        int durationSeconds,
        int questionsAttempted,
        int questionsCorrect,
        BigDecimal accuracyRate,
        Instant startedAt,
        Instant finishedAt,
        Instant createdAt) {

    public static StudySessionResponse from(StudySession session) {
        return new StudySessionResponse(
                session.getId(),
                session.getTopicId(),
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
