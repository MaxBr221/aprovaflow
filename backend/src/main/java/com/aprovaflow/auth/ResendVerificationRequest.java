package com.aprovaflow.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

public record ResendVerificationRequest(
        @Email(message = "Informe um e-mail válido.")
        @Size(max = 255, message = "O e-mail deve ter no máximo 255 caracteres.")
        String email) {}
