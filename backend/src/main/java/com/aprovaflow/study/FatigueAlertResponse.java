package com.aprovaflow.study;

import java.math.BigDecimal;

public record FatigueAlertResponse(
        FatigueLevel level,
        long continuousMinutes,
        BigDecimal baselineAccuracyRate,
        BigDecimal currentAccuracyRate,
        BigDecimal accuracyDropPoints,
        String message) {}
