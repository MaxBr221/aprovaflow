package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class JwtConfigTest {

    private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void acceptsValidSecretWithAtLeast32Utf8BytesAndPositiveExpiration() {
        JwtProperties properties = new JwtProperties(VALID_SECRET, Duration.ofHours(1), "aprovaflow-api");

        assertThat(properties.secret()).isEqualTo(VALID_SECRET);
        assertThat(properties.expiration()).isEqualTo(Duration.ofHours(1));
        assertThat(properties.issuer()).isEqualTo("aprovaflow-api");
    }

    @Test
    void rejectsNullBlankOrShortSecret() {
        assertThatThrownBy(() -> new JwtProperties(null, Duration.ofHours(1), "aprovaflow-api"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties("   ", Duration.ofHours(1), "aprovaflow-api"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties("a".repeat(31), Duration.ofHours(1), "aprovaflow-api"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNonPositiveExpirationOrBlankIssuer() {
        assertThatThrownBy(() -> new JwtProperties(VALID_SECRET, Duration.ZERO, "aprovaflow-api"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties(VALID_SECRET, Duration.ofSeconds(-5), "aprovaflow-api"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties(VALID_SECRET, Duration.ofHours(1), "  "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void toStringMasksSecret() {
        JwtProperties properties = new JwtProperties(VALID_SECRET, Duration.ofHours(1), "aprovaflow-api");

        assertThat(properties.toString()).doesNotContain(VALID_SECRET);
    }
}
