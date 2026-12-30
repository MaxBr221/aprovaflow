package com.aprovaflow.auth;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_UTF8_BYTES = 72;

    private PasswordPolicy() {}

    public static void validate(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new BusinessRuleException("A senha é obrigatória.");
        }
        if (rawPassword.length() < MIN_LENGTH) {
            throw new BusinessRuleException(
                    "A senha deve ter pelo menos " + MIN_LENGTH + " caracteres.");
        }
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_UTF8_BYTES) {
            throw new BusinessRuleException(
                    "A senha deve ter no máximo " + MAX_UTF8_BYTES + " bytes em UTF-8.");
        }
    }
}
