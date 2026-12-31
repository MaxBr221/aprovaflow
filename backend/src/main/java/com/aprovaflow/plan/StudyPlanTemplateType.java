package com.aprovaflow.plan;

import com.aprovaflow.common.exception.BadRequestException;
import java.util.Locale;

public enum StudyPlanTemplateType {
    POLICIAL,
    TRIBUNAIS,
    ADMINISTRATIVO,
    INSS,
    BANCOS,
    FISCAL,
    OAB,
    ENEM;

    public static StudyPlanTemplateType fromPath(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            throw invalidType();
        }
        try {
            return StudyPlanTemplateType.valueOf(rawType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw invalidType();
        }
    }

    private static BadRequestException invalidType() {
        return new BadRequestException(
                "Tipo de template inválido. Valores aceitos: POLICIAL, TRIBUNAIS, ADMINISTRATIVO, INSS, BANCOS, FISCAL, OAB, ENEM.");
    }
}
