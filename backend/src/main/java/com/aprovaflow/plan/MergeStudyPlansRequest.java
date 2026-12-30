package com.aprovaflow.plan;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record MergeStudyPlansRequest(
        @NotNull(message = "Selecione ao menos 2 editais para mesclar.")
        @Size(min = 2, max = 10, message = "Selecione entre 2 e 10 editais para mesclar.")
        List<@NotNull(message = "O identificador do edital não pode ser nulo.") UUID> sourcePlanIds,

        @NotBlank(message = "O nome do edital mesclado é obrigatório.")
        @Size(max = StudyPlan.MAX_NAME_LENGTH, message = "O nome do edital deve ter no máximo 150 caracteres.")
        String name,

        @Size(max = StudyPlan.MAX_DESCRIPTION_LENGTH, message = "A descrição deve ter no máximo 500 caracteres.")
        String description,

        LocalDate examDate,
        boolean activate) {}
