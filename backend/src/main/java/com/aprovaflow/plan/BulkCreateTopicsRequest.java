package com.aprovaflow.plan;

import jakarta.validation.constraints.NotBlank;

public record BulkCreateTopicsRequest(
        @NotBlank(message = "Informe ao menos uma linha de tópico.")
        String rawText) {}
