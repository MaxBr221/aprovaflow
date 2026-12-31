package com.aprovaflow.ai;

public enum AiOperation {
    EDITAL_EXTRACTION("extrações de edital"),
    ANALYSIS("análises de IA");

    private final String featureLabel;

    AiOperation(String featureLabel) {
        this.featureLabel = featureLabel;
    }

    public String featureLabel() {
        return featureLabel;
    }
}
