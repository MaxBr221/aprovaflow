package com.aprovaflow.study;

import jakarta.validation.constraints.NotNull;

public record ReviewFlashcardRequest(
        @NotNull(message = "A avaliação da revisão é obrigatória.")
        FlashcardRating rating) {}
