package com.aprovaflow.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;

public record EvolutionPointResponse(
        String key,
        String label,
        LocalDate startDate,
        LocalDate endDate,
        int totalMinutes,
        BigDecimal hours,
        long questionsAttempted,
        long questionsCorrect,
        BigDecimal accuracyRate) {}
