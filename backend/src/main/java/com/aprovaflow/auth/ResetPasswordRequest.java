package com.aprovaflow.auth;

import jakarta.validation.constraints.NotBlank;

public record ResetPasswordRequest(
        String token,

        @NotBlank(message = "A nova senha é obrigatória.")
        String newPassword) {

    @Override
    public String toString() {
        return "ResetPasswordRequest{token='[REDACTED]', newPassword='[REDACTED]'}";
    }
}
