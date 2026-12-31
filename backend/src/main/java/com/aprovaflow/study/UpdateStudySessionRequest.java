package com.aprovaflow.study;

import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;

public record UpdateStudySessionRequest(
        UUID topicId,

        StudyType studyType,

        @Min(value = 1, message = "A duração da sessão deve ser de pelo menos 1 segundo.")
        Integer durationSeconds,

        @Min(value = 0, message = "A quantidade de questões resolvidas não pode ser negativa.")
        Integer questionsAttempted,

        @Min(value = 0, message = "A quantidade de acertos não pode ser negativa.")
        Integer questionsCorrect,

        Instant startedAt,
        Instant finishedAt) {}
