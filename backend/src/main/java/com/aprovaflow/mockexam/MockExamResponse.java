package com.aprovaflow.mockexam;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record MockExamResponse(
        UUID id,
        UUID planId,
        String title,
        LocalDate takenOn,
        MockExamScoringMode scoringMode,
        BigDecimal wrongPenalty,
        int totalQuestions,
        int correctAnswers,
        int wrongAnswers,
        int blankAnswers,
        BigDecimal rawScore,
        BigDecimal netScore,
        BigDecimal netPercentage,
        Integer durationMinutes,
        String notes,
        Instant createdAt,
        Instant updatedAt) {

    public static MockExamResponse from(MockExam exam) {
        return new MockExamResponse(
                exam.getId(),
                exam.getPlanId(),
                exam.getTitle(),
                exam.getTakenOn(),
                exam.getScoringMode(),
                exam.getWrongPenalty(),
                exam.getTotalQuestions(),
                exam.getCorrectAnswers(),
                exam.getWrongAnswers(),
                exam.getBlankAnswers(),
                exam.getRawScore(),
                exam.getNetScore(),
                exam.getNetPercentage(),
                exam.getDurationMinutes(),
                exam.getNotes(),
                exam.getCreatedAt(),
                exam.getUpdatedAt());
    }
}
