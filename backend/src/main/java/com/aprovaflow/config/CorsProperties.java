package com.aprovaflow.config;

import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.security.cors")
public record CorsProperties(List<String> allowedOrigins) {

    public CorsProperties {
        if (allowedOrigins == null || allowedOrigins.isEmpty()) {
            allowedOrigins = List.of();
        } else {
            Set<String> normalized = new LinkedHashSet<>();
            for (String entry : allowedOrigins) {
                if (entry == null) {
                    continue;
                }
                for (String token : entry.split(",")) {
                    String trimmed = token.trim();
                    if (!trimmed.isEmpty()) {
                        normalized.add(validateAndNormalizeOrigin(trimmed));
                    }
                }
            }
            allowedOrigins = List.copyOf(normalized);
        }
    }

    public static CorsProperties of(String commaSeparatedOrigins) {
        if (commaSeparatedOrigins == null || commaSeparatedOrigins.isBlank()) {
            return new CorsProperties(List.of());
        }
        return new CorsProperties(Arrays.asList(commaSeparatedOrigins.split(",")));
    }

    private static String validateAndNormalizeOrigin(String rawOrigin) {
        if (rawOrigin.contains("*")) {
            throw new IllegalArgumentException("CORS_ALLOWED_ORIGINS não permite curinga '*'.");
        }

        final URI uri;
        try {
            uri = URI.create(rawOrigin);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Origem CORS inválida: " + rawOrigin, ex);
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalArgumentException("Origem CORS deve usar http ou https: " + rawOrigin);
        }

        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("Origem CORS deve informar host válido: " + rawOrigin);
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Origem CORS não deve conter credenciais: " + rawOrigin);
        }
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Origem CORS não deve conter query ou fragmento: " + rawOrigin);
        }

        String path = uri.getPath();
        if (path != null && !path.isEmpty() && !"/".equals(path)) {
            throw new IllegalArgumentException("Origem CORS não deve conter caminho: " + rawOrigin);
        }

        String host = uri.getHost().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        return port != -1 ? scheme + "://" + host + ":" + port : scheme + "://" + host;
    }
}
