package com.aprovaflow.plan;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ExtractStudyPlanTextRequest(
        @NotBlank(message = "Informe o texto do edital para extrair matérias e tópicos.")
        @Size(max = 250_000, message = "O texto enviado excede o tamanho máximo suportado.")
        String rawText) {}
