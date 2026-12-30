package com.aprovaflow.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailyStudyHoursResponse(
        LocalDate date,
        int totalMinutes,
        BigDecimal hours,
        long questionsAttempted,
        long questionsCorrect,
        BigDecimal accuracyRate) {

    public DailyStudyHoursResponse(LocalDate date, int totalMinutes, BigDecimal hours) {
        this(date, totalMinutes, hours, 0L, 0L, null);
    }
}
