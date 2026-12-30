package com.aprovaflow.study;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

public record RecordStudySessionRequest(
        @NotNull(message = "O tópico da sessão é obrigatório.")
        UUID topicId,

        @NotNull(message = "O tipo de estudo é obrigatório.")
        StudyType studyType,

        @NotNull(message = "A duração da sessão é obrigatória.")
        @Min(value = 1, message = "A duração da sessão deve ser de pelo menos 1 segundo.")
        Integer durationSeconds,

        @NotNull(message = "A quantidade de questões resolvidas é obrigatória.")
        @Min(value = 0, message = "A quantidade de questões resolvidas não pode ser negativa.")
        Integer questionsAttempted,

        @NotNull(message = "A quantidade de acertos é obrigatória.")
        @Min(value = 0, message = "A quantidade de acertos não pode ser negativa.")
        Integer questionsCorrect,

        Instant startedAt,
        Instant finishedAt) {}
