package com.aprovaflow.plan;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public record ReorderSubjectsRequest(
        @NotNull(message = "A lista de matérias para reordenação é obrigatória.")
        List<@NotNull(message = "O identificador da matéria não pode ser nulo.") UUID> subjectIds) {}
