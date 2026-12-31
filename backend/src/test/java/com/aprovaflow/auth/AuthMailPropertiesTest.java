package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class AuthMailPropertiesTest {

    @Test
    void allowsDisabledMailWithoutSmtpHostAndNormalizesFrontendBaseUrl() {
        AuthMailProperties properties = new AuthMailProperties(
                false,
                "no-reply@aprovaflow.local",
                "http://localhost:5173/",
                "",
                587,
                "",
                "",
                true,
                true);

        assertThat(properties.enabled()).isFalse();
        assertThat(properties.from()).isEqualTo("no-reply@aprovaflow.local");
        assertThat(properties.frontendBaseUrl()).isEqualTo("http://localhost:5173");
    }

    @Test
    void rejectsEnabledMailWhenSmtpHostOrFromMissingOrFrontendUrlUnsafe() {
        assertThatThrownBy(() -> new AuthMailProperties(
                        true,
                        "no-reply@aprovaflow.com",
                        "http://localhost:5173",
                        "   ",
                        587,
                        "",
                        "",
                        true,
                        true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SMTP_HOST");

        assertThatThrownBy(() -> new AuthMailProperties(
                        true,
                        " ",
                        "http://localhost:5173",
                        "smtp.example.com",
                        587,
                        "",
                        "",
                        true,
                        true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_FROM");

        assertThatThrownBy(() -> new AuthMailProperties(
                        false,
                        "no-reply@aprovaflow.local",
                        "javascript:alert(1)",
                        "",
                        587,
                        "",
                        "",
                        true,
                        true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_FRONTEND_URL");
    }

    @Test
    void masksSmtpPasswordInToString() {
        AuthMailProperties properties = new AuthMailProperties(
                true,
                "no-reply@aprovaflow.com",
                "https://app.aprovaflow.com",
                "smtp.example.com",
                587,
                "user",
                "super-secret-smtp-pass",
                true,
                true);

        assertThat(properties.toString()).doesNotContain("super-secret-smtp-pass");
    }
}
