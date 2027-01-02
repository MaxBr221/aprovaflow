package com.aprovaflow.support;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.support")
public record SupportProperties(String toEmail) {

    public SupportProperties {
        toEmail = toEmail == null ? "" : toEmail.trim();
    }

    public String resolveRecipient(String mailFrom) {
        if (!toEmail.isBlank()) {
            return toEmail;
        }
        if (mailFrom != null && !mailFrom.isBlank() && !mailFrom.endsWith(".local")) {
            return mailFrom.trim();
        }
        return "";
    }
}
