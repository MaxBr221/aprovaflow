package com.aprovaflow.mockexam;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record SaveMockExamRequest(
        @NotNull(message = "O edital do simulado é obrigatório.")
        UUID planId,

        @NotBlank(message = "O título do simulado é obrigatório.")
        @Size(max = MockExam.MAX_TITLE_LENGTH, message = "O título do simulado deve ter no máximo 150 caracteres.")
        String title,

        @NotNull(message = "A data de realização do simulado é obrigatória.")
        LocalDate takenOn,

        @NotNull(message = "O critério de pontuação do simulado é obrigatório.")
        MockExamScoringMode scoringMode,

        @DecimalMin(value = "0.0", message = "A penalidade por erro deve estar entre 0 e 2 pontos.")
        @DecimalMax(value = "2.0", message = "A penalidade por erro deve estar entre 0 e 2 pontos.")
        BigDecimal wrongPenalty,

        @NotNull(message = "O total de questões do simulado é obrigatório.")
        @Min(value = 1, message = "O total de questões do simulado deve ser maior que zero.")
        @Max(value = MockExam.MAX_TOTAL_QUESTIONS, message = "O total de questões do simulado deve ser no máximo 10000.")
        Integer totalQuestions,

        @NotNull(message = "A quantidade de acertos é obrigatória.")
        @Min(value = 0, message = "A quantidade de acertos não pode ser negativa.")
        Integer correctAnswers,

        @NotNull(message = "A quantidade de erros é obrigatória.")
        @Min(value = 0, message = "A quantidade de erros não pode ser negativa.")
        Integer wrongAnswers,

        @NotNull(message = "A quantidade de questões em branco é obrigatória.")
        @Min(value = 0, message = "A quantidade de questões em branco não pode ser negativa.")
        Integer blankAnswers,

        @Min(value = 1, message = "A duração do simulado deve ser maior que zero.")
        Integer durationMinutes,

        @Size(max = MockExam.MAX_NOTES_LENGTH, message = "As observações do simulado devem ter no máximo 500 caracteres.")
        String notes) {

    public MockExam.Spec toSpec() {
        return new MockExam.Spec(
                planId,
                title,
                takenOn,
                scoringMode,
                wrongPenalty,
                totalQuestions,
                correctAnswers,
                wrongAnswers,
                blankAnswers,
                durationMinutes,
                notes);
    }
}
