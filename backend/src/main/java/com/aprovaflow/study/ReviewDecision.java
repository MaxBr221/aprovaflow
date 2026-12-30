package com.aprovaflow.study;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ReviewDecision(
        ReviewStatus status,
        BigDecimal accuracyRate,
        LocalDate nextReviewDate) {}
