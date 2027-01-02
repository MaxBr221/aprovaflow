package com.aprovaflow.support;

public enum SupportTicketStatus {
    OPEN("Recebido"),
    IN_PROGRESS("Em análise"),
    RESOLVED("Respondido");

    private final String label;

    SupportTicketStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
