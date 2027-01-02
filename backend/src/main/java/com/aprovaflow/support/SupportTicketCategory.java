package com.aprovaflow.support;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Locale;

public enum SupportTicketCategory {
    QUESTION("Dúvida"),
    BUG("Problema / Bug"),
    FEEDBACK("Sugestão"),
    BILLING("Planos e Assinatura"),
    OTHER("Outro");

    private final String label;

    SupportTicketCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    @JsonCreator
    public static SupportTicketCategory fromValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (SupportTicketCategory value : values()) {
            if (value.name().equals(normalized)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Categoria de suporte inválida: " + raw);
    }
}
