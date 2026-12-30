package com.aprovaflow.study;

import com.aprovaflow.common.exception.BadRequestException;
import java.util.Locale;

public enum ReviewStatus {
    CRITICAL,
    ATTENTION,
    MASTERED;

    public static ReviewStatus fromQueryParam(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return null;
        }
        try {
            return ReviewStatus.valueOf(rawStatus.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException(
                    "Status de revisão inválido. Valores aceitos: CRITICAL, ATTENTION, MASTERED.");
        }
    }
}
