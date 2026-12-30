package com.aprovaflow.plan;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SaveSubjectRequest(
        @NotBlank(message = "O nome da matéria é obrigatório.")
        @Size(max = Subject.MAX_NAME_LENGTH, message = "O nome da matéria deve ter no máximo 150 caracteres.")
        String name,

        @NotBlank(message = "A cor da matéria deve estar no formato #RRGGBB.")
        @Pattern(regexp = "^\\s*#[0-9A-Fa-f]{6}\\s*$", message = "A cor da matéria deve estar no formato #RRGGBB.")
        String colorHex,

        @NotNull(message = "O peso da matéria é obrigatório.")
        @Min(value = Subject.MIN_WEIGHT, message = "O peso da matéria deve ser entre 1 e 3.")
        @Max(value = Subject.MAX_WEIGHT, message = "O peso da matéria deve ser entre 1 e 3.")
        Integer weight) {}
