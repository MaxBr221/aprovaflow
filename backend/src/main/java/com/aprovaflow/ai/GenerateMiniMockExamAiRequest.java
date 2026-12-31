package com.aprovaflow.ai;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;

public record GenerateMiniMockExamAiRequest(
        UUID subjectId,

        MiniMockExamBoardStyle boardStyle,

        @Min(value = 3, message = "Informe entre 3 e 5 questões por mini-simulado.")
        @Max(value = 5, message = "Informe entre 3 e 5 questões por mini-simulado.")
        Integer questionCount) {}
