package com.aprovaflow.dashboard;

import com.aprovaflow.common.exception.BadRequestException;
import java.util.Locale;

public enum AnalyticsRange {
    WEEK(7),
    MONTH(30),
    QUARTER(90),
    YEAR(365),
    ALL(0),
    CUSTOM(0);

    private final int days;

    AnalyticsRange(int days) {
        this.days = days;
    }

    public int getDays() {
        return days;
    }

    public static AnalyticsRange fromQueryParam(String rawRange) {
        if (rawRange == null || rawRange.isBlank()) {
            return WEEK;
        }
        try {
            return AnalyticsRange.valueOf(rawRange.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException(
                    "Intervalo inválido. Valores aceitos: week, month, quarter, year, all, custom.");
        }
    }
}
