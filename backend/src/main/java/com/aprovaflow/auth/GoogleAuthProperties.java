package com.aprovaflow.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.auth.google")
public record GoogleAuthProperties(String clientId, String jwkSetUri) {

    public static final String DEFAULT_JWK_SET_URI = "https://www.googleapis.com/oauth2/v3/certs";

    public GoogleAuthProperties {
        clientId = clientId == null ? "" : clientId.trim();
        jwkSetUri = (jwkSetUri == null || jwkSetUri.isBlank()) ? DEFAULT_JWK_SET_URI : jwkSetUri.trim();
    }

    public boolean isConfigured() {
        return !clientId.isEmpty();
    }
}
