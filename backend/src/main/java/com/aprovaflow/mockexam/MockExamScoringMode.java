package com.aprovaflow.mockexam;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.math.RoundingMode;

public enum MockExamScoringMode {
    CEBRASPE(BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP)),
    MULTIPLE_CHOICE(BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP)),
    CUSTOM(null);

    private static final BigDecimal MAX_WRONG_PENALTY = new BigDecimal("2.0000");

    private final BigDecimal fixedPenalty;

    MockExamScoringMode(BigDecimal fixedPenalty) {
        this.fixedPenalty = fixedPenalty;
    }

    public BigDecimal resolvePenalty(BigDecimal requestedPenalty) {
        if (fixedPenalty != null) {
            return fixedPenalty;
        }
        if (requestedPenalty == null
                || requestedPenalty.compareTo(BigDecimal.ZERO) < 0
                || requestedPenalty.compareTo(MAX_WRONG_PENALTY) > 0) {
            throw new BusinessRuleException(
                    "Informe a penalidade por questão errada entre 0 e 2 pontos para o critério personalizado.");
        }
        return requestedPenalty.setScale(4, RoundingMode.HALF_UP);
    }
}
