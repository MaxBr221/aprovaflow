package com.aprovaflow.auth;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.mail")
public record AuthMailProperties(
        boolean enabled,
        String from,
        String frontendBaseUrl,
        String smtpHost,
        int smtpPort,
        String smtpUsername,
        String smtpPassword,
        boolean smtpAuth,
        boolean smtpStarttls) {

    private static final String DEFAULT_FROM = "no-reply@aprovaflow.local";
    private static final String DEFAULT_FRONTEND_URL = "http://localhost:5173";
    private static final int DEFAULT_SMTP_PORT = 587;

    public AuthMailProperties {
        if (enabled && (smtpHost == null || smtpHost.isBlank())) {
            throw new IllegalStateException("SMTP_HOST é obrigatório quando MAIL_ENABLED=true.");
        }
        if (enabled && (from == null || from.isBlank())) {
            throw new IllegalStateException("MAIL_FROM é obrigatório quando MAIL_ENABLED=true.");
        }
        if (smtpPort <= 0 || smtpPort > 65535) {
            smtpPort = DEFAULT_SMTP_PORT;
        }
        from = (from == null || from.isBlank()) ? DEFAULT_FROM : from.trim();
        frontendBaseUrl = (frontendBaseUrl == null || frontendBaseUrl.isBlank())
                ? DEFAULT_FRONTEND_URL
                : normalizeAndValidateHttpUrl(frontendBaseUrl.trim());
        smtpHost = smtpHost == null ? "" : smtpHost.trim();
        smtpUsername = smtpUsername == null ? "" : smtpUsername.trim();
        smtpPassword = smtpPassword == null ? "" : smtpPassword;
    }

    @Override
    public String toString() {
        return "AuthMailProperties{enabled=" + enabled
                + ", from='" + from + '\''
                + ", frontendBaseUrl='" + frontendBaseUrl + '\''
                + ", smtpHost='" + smtpHost + '\''
                + ", smtpPort=" + smtpPort
                + ", smtpPassword='[REDACTED]'}";
    }

    private static String normalizeAndValidateHttpUrl(String rawUrl) {
        try {
            URI uri = URI.create(rawUrl);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null
                    || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                    || host == null
                    || host.isBlank()) {
                throw new IllegalStateException(
                        "APP_FRONTEND_URL inválido: use URL http:// ou https:// com host.");
            }
            return rawUrl.replaceAll("/+$", "");
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "APP_FRONTEND_URL inválido: use URL http:// ou https:// com host.", ex);
        }
    }
}
