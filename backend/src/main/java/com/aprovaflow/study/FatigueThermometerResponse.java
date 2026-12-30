package com.aprovaflow.study;

import java.math.BigDecimal;

public record FatigueThermometerResponse(
        FatigueLevel level,
        boolean alertTriggered,
        int thresholdMinutes,
        long maxContinuousMinutes,
        long baselineQuestionsAttempted,
        BigDecimal baselineAccuracyRate,
        long prolongedQuestionsAttempted,
        BigDecimal prolongedAccuracyRate,
        BigDecimal accuracyDropPoints,
        String message) {}
