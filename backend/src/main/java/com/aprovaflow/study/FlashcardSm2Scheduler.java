package com.aprovaflow.study;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

public final class FlashcardSm2Scheduler {

    public static final BigDecimal INITIAL_EASE_FACTOR = new BigDecimal("2.50");
    public static final BigDecimal MIN_EASE_FACTOR = new BigDecimal("1.30");

    private FlashcardSm2Scheduler() {}

    public static ScheduleResult schedule(
            BigDecimal currentEaseFactor,
            int currentIntervalDays,
            int currentRepetitions,
            int currentLapses,
            FlashcardRating rating,
            LocalDate todayUtc) {
        double safeEase = currentEaseFactor == null
                ? INITIAL_EASE_FACTOR.doubleValue()
                : Math.max(MIN_EASE_FACTOR.doubleValue(), currentEaseFactor.doubleValue());
        int safeReps = Math.max(0, currentRepetitions);
        int safeInterval = Math.max(0, currentIntervalDays);
        int safeLapses = Math.max(0, currentLapses);

        int q = rating.quality();
        double delta = 0.1 - (5 - q) * (0.08 + (5 - q) * 0.02);
        BigDecimal nextEase = BigDecimal.valueOf(Math.max(MIN_EASE_FACTOR.doubleValue(), safeEase + delta))
                .setScale(2, RoundingMode.HALF_UP);

        if (rating == FlashcardRating.AGAIN) {
            return new ScheduleResult(nextEase, 0, 0, safeLapses + 1, todayUtc);
        }

        if (rating == FlashcardRating.DONE) {
            return new ScheduleResult(nextEase, Math.max(1, safeInterval), safeReps + 1, safeLapses, todayUtc);
        }

        int nextInterval = switch (rating) {
            case HARD -> safeReps == 0
                    ? 1
                    : safeReps == 1
                            ? 3
                            : Math.max(safeInterval + 1, (int) Math.round(safeInterval * 1.2));
            case GOOD -> safeReps == 0
                    ? 1
                    : safeReps == 1
                            ? 6
                            : Math.max(safeInterval + 1, (int) Math.round(safeInterval * safeEase));
            case EASY -> safeReps == 0
                    ? 4
                    : safeReps == 1
                            ? 8
                            : Math.max(safeInterval + 2, (int) Math.round(safeInterval * safeEase * 1.3));
            case AGAIN, DONE -> 0;
        };

        return new ScheduleResult(
                nextEase,
                nextInterval,
                safeReps + 1,
                safeLapses,
                todayUtc.plusDays(nextInterval));
    }

    public record ScheduleResult(
            BigDecimal easeFactor,
            int intervalDays,
            int repetitions,
            int lapses,
            LocalDate nextReviewDate) {}
}
