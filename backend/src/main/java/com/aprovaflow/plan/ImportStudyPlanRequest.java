package com.aprovaflow.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record ImportStudyPlanRequest(
        @NotBlank(message = "O nome do edital é obrigatório.")
        @Size(max = StudyPlan.MAX_NAME_LENGTH, message = "O nome do edital deve ter no máximo 150 caracteres.")
        String name,

        @Size(max = StudyPlan.MAX_DESCRIPTION_LENGTH, message = "A descrição do edital deve ter no máximo 500 caracteres.")
        String description,

        LocalDate examDate,

        boolean activate,

        @NotEmpty(message = "Informe ao menos uma matéria para importar o edital.")
        @Size(max = 50, message = "O edital importado deve ter no máximo 50 matérias.")
        List<@Valid @NotNull ImportSubjectItem> subjects) {

    public record ImportSubjectItem(
            @NotBlank(message = "O nome da matéria é obrigatório.")
            @Size(max = Subject.MAX_NAME_LENGTH, message = "O nome da matéria deve ter no máximo 150 caracteres.")
            String name,

            @NotBlank(message = "A cor da matéria deve estar no formato #RRGGBB.")
            @Pattern(regexp = "^\\s*#[0-9A-Fa-f]{6}\\s*$", message = "A cor da matéria deve estar no formato #RRGGBB.")
            String colorHex,

            @NotNull(message = "O peso da matéria é obrigatório.")
            @Min(value = Subject.MIN_WEIGHT, message = "O peso da matéria deve ser entre 1 e 3.")
            @Max(value = Subject.MAX_WEIGHT, message = "O peso da matéria deve ser entre 1 e 3.")
            Integer weight,

            @NotNull(message = "A lista de tópicos da matéria é obrigatória.")
            @Size(max = 300, message = "Cada matéria importada pode conter no máximo 300 tópicos.")
            List<@Valid @NotNull ImportTopicItem> topics) {}

    public record ImportTopicItem(
            @NotBlank(message = "O nome do tópico é obrigatório.")
            @Size(max = Topic.MAX_NAME_LENGTH, message = "O nome do tópico deve ter no máximo 300 caracteres.")
            String name,

            @Size(
                    max = Topic.MAX_EXTERNAL_URL_LENGTH,
                    message = "O link do caderno de questões deve ter no máximo 1000 caracteres.")
            String externalQuestionsUrl) {}
}
