package com.aprovaflow.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.auth.tokens")
public record AuthActionProperties(
        Duration emailVerificationTtl,
        Duration passwordResetTtl) {

    public AuthActionProperties {
        emailVerificationTtl = emailVerificationTtl == null
                ? Duration.ofHours(24)
                : requirePositive(emailVerificationTtl, "AUTH_EMAIL_VERIFICATION_TTL");
        passwordResetTtl = passwordResetTtl == null
                ? Duration.ofHours(1)
                : requirePositive(passwordResetTtl, "AUTH_PASSWORD_RESET_TTL");
    }

    private static Duration requirePositive(Duration value, String name) {
        if (value.isZero() || value.isNegative()) {
            throw new IllegalStateException(name + " deve ser positivo.");
        }
        return value;
    }
}
