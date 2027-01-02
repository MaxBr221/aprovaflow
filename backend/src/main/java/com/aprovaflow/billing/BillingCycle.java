package com.aprovaflow.billing;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

public enum BillingCycle {
    MONTHLY("monthly"),
    ANNUAL("annual");

    private final String wireValue;

    BillingCycle(String wireValue) {
        this.wireValue = wireValue;
    }

    @JsonValue
    public String wireValue() {
        return wireValue;
    }

    @JsonCreator
    public static BillingCycle fromValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (BillingCycle cycle : values()) {
            if (cycle.wireValue.equals(normalized)) {
                return cycle;
            }
        }
        throw new IllegalArgumentException("Ciclo de cobrança inválido: " + raw);
    }
}
