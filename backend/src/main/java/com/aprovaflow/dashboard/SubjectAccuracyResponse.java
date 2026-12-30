package com.aprovaflow.dashboard;

import java.math.BigDecimal;
import java.util.UUID;

public record SubjectAccuracyResponse(
        UUID subjectId,
        String subjectName,
        String subjectColorHex,
        long questionsAttempted,
        long questionsCorrect,
        BigDecimal accuracyRate) {}
