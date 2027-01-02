package com.aprovaflow.admin;

import jakarta.validation.constraints.NotNull;

public record AdminCourtesyProRequest(
        @NotNull(message = "Escolha a ação de cortesia Pro.") CourtesyProAction action) {}
