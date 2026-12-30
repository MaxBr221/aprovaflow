package com.aprovaflow.study;

import java.time.Instant;
import java.util.UUID;

public record SessionAnalyticsRow(
        UUID subjectId,
        String subjectName,
        String subjectColorHex,
        int durationSeconds,
        int questionsAttempted,
        int questionsCorrect,
        Instant startedAt,
        Instant finishedAt) {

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
                durationSeconds,
                questionsAttempted,
                questionsCorrect,
                finishedAt != null ? finishedAt.minusSeconds(durationSeconds) : null,
                finishedAt);
    }
}
