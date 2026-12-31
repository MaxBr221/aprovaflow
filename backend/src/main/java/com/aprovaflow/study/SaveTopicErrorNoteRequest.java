package com.aprovaflow.study;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SaveTopicErrorNoteRequest(
        @NotBlank(message = "A pergunta ou resumo do erro é obrigatório.")
        @Size(max = TopicErrorNote.MAX_SUMMARY_LENGTH, message = "A frente do flashcard deve ter no máximo 600 caracteres.")
        String summary,

        @Size(max = TopicErrorNote.MAX_DETAILS_LENGTH, message = "Os detalhes do erro devem ter no máximo 2000 caracteres.")
        String details,

        @Size(max = TopicErrorNote.MAX_QUESTION_URL_LENGTH, message = "O link da questão deve ter no máximo 1000 caracteres.")
        String questionUrl,

        FlashcardType cardType,

        @Size(max = TopicErrorNote.MAX_ANSWER_LENGTH, message = "O gabarito deve ter no máximo 500 caracteres.")
        String answer) {

    public SaveTopicErrorNoteRequest(String summary, String details, String questionUrl) {
        this(summary, details, questionUrl, FlashcardType.BASIC, null);
    }
}
