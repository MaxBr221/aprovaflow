package com.aprovaflow.auth;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.auth.jwt")
public record JwtProperties(String secret, Duration expiration, String issuer) {

    public static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("JWT_SECRET é obrigatório.");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException(
                    "JWT_SECRET deve ter pelo menos " + MIN_SECRET_BYTES + " bytes em UTF-8.");
        }
        if (expiration == null || expiration.isZero() || expiration.isNegative()) {
            throw new IllegalArgumentException("JWT_EXPIRATION deve ser positivo.");
        }
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("JWT_ISSUER é obrigatório.");
        }
    }

    @Override
    public String toString() {
        return "JwtProperties{secret='[REDACTED]', expiration=" + expiration + ", issuer='" + issuer + "'}";
    }
}
