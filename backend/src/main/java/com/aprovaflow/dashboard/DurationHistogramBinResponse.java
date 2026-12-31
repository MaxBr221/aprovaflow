package com.aprovaflow.dashboard;

import java.math.BigDecimal;

public record DurationHistogramBinResponse(
        String key,
        String label,
        int minMinutes,
        Integer maxMinutesExclusive,
        long sessionCount,
        long totalDurationSeconds,
        BigDecimal totalHours,
        BigDecimal sessionPercentage,
        BigDecimal accuracyRate) {}
