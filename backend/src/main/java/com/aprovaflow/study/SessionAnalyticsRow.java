package com.aprovaflow.study;

import java.time.Instant;
import java.util.UUID;

public record SessionAnalyticsRow(
        UUID subjectId,
        String subjectName,
        String subjectColorHex,
        UUID topicId,
        String topicName,
        StudyType studyType,
        int durationSeconds,
        int questionsAttempted,
        int questionsCorrect,
        Instant startedAt,
        Instant finishedAt) {

    public SessionAnalyticsRow(
            UUID subjectId,
            String subjectName,
            String subjectColorHex,
            StudyType studyType,
            int durationSeconds,
            int questionsAttempted,
            int questionsCorrect,
            Instant startedAt,
            Instant finishedAt) {
        this(
                subjectId,
                subjectName,
                subjectColorHex,
                null,
                null,
                studyType,
                durationSeconds,
                questionsAttempted,
                questionsCorrect,
                startedAt,
                finishedAt);
    }

    public SessionAnalyticsRow(
            UUID subjectId,
            String subjectName,
            String subjectColorHex,
            int durationSeconds,
            int questionsAttempted,
            int questionsCorrect,
            Instant startedAt,
            Instant finishedAt) {
        this(
                subjectId,
                subjectName,
                subjectColorHex,
                null,
                null,
                questionsAttempted > 0 ? StudyType.QUESTIONS : StudyType.THEORY,
                durationSeconds,
                questionsAttempted,
                questionsCorrect,
                startedAt,
                finishedAt);
    }

    public SessionAnalyticsRow(
            UUID subjectId,
            String subjectName,
            String subjectColorHex,
            int durationSeconds,
            int questionsAttempted,
            int questionsCorrect,
            Instant finishedAt) {
        this(
                subjectId,
                subjectName,
                subjectColorHex,
                null,
                null,
                questionsAttempted > 0 ? StudyType.QUESTIONS : StudyType.THEORY,
                durationSeconds,
                questionsAttempted,
                questionsCorrect,
                finishedAt != null ? finishedAt.minusSeconds(durationSeconds) : null,
                finishedAt);
    }

    public StudyType resolvedStudyType() {
        return studyType != null ? studyType : StudyType.THEORY;
    }
}
