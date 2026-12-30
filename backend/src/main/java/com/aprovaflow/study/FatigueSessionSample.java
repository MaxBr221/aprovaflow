package com.aprovaflow.study;

import java.time.Instant;

public record FatigueSessionSample(
        int durationSeconds,
        int questionsAttempted,
        int questionsCorrect,
        Instant startedAt,
        Instant finishedAt) {}
