package com.aprovaflow.study;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

public record ScheduleManualReviewRequest(
        @NotNull(message = "O tópico da revisão é obrigatório.")
        UUID topicId,

        @NotNull(message = "A data da próxima revisão é obrigatória.")
        LocalDate nextReviewDate,

        ReviewStatus status) {}
