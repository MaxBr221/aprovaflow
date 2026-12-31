package com.aprovaflow.ai;

import com.aprovaflow.study.FlashcardType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record GenerateFlashcardsAiRequest(
        UUID topicId,

        @Size(max = 6000, message = "O texto base deve ter no máximo 6000 caracteres.")
        String sourceText,

        FlashcardType preferredType,

        @Min(value = 1, message = "Informe entre 1 e 8 flashcards por geração.")
        @Max(value = 8, message = "Informe entre 1 e 8 flashcards por geração.")
        Integer maxCards,

        @Size(max = 6_000_000, message = "A imagem enviada excede o limite permitido (4 MB).")
        String imageBase64,

        @Size(max = 40, message = "MIME type da imagem inválido.")
        String imageMimeType) {

    public GenerateFlashcardsAiRequest(
            UUID topicId,
            String sourceText,
            FlashcardType preferredType,
            Integer maxCards) {
        this(topicId, sourceText, preferredType, maxCards, null, null);
    }

    @Override
    public String toString() {
        return "GenerateFlashcardsAiRequest{topicId=" + topicId
                + ", preferredType=" + preferredType
                + ", maxCards=" + maxCards
                + ", hasImage=" + (imageBase64 != null && !imageBase64.isBlank())
                + '}';
    }
}
