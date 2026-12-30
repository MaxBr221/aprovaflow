package com.aprovaflow.auth;

import com.aprovaflow.user.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "Nome é obrigatório.")
        @Size(max = User.MAX_NAME_LENGTH, message = "Nome deve ter no máximo 120 caracteres.")
        String name,

        @NotBlank(message = "E-mail é obrigatório.")
        @Email(message = "E-mail inválido.")
        @Size(max = User.MAX_EMAIL_LENGTH, message = "E-mail deve ter no máximo 254 caracteres.")
        String email,

        @NotBlank(message = "Senha é obrigatória.")
        @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_UTF8_BYTES,
                message = "A senha deve ter entre 8 e 72 caracteres.")
        String password) {

    @Override
    public String toString() {
        return "RegisterRequest{email='[REDACTED]', password='[REDACTED]'}";
    }
}
