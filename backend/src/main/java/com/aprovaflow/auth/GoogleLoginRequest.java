package com.aprovaflow.auth;

import jakarta.validation.constraints.NotBlank;

public record GoogleLoginRequest(
        @NotBlank(message = "O idToken do Google é obrigatório.")
        String idToken) {

    @Override
    public String toString() {
        return "GoogleLoginRequest{idToken='[REDACTED]'}";
    }
}
