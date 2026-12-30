package com.aprovaflow.plan;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record SaveStudyPlanRequest(
        @NotBlank(message = "O nome do edital é obrigatório.")
        @Size(max = StudyPlan.MAX_NAME_LENGTH, message = "O nome do edital deve ter no máximo 150 caracteres.")
        String name,

        @Size(max = StudyPlan.MAX_DESCRIPTION_LENGTH, message = "A descrição do edital deve ter no máximo 500 caracteres.")
        String description,

        LocalDate examDate) {}
