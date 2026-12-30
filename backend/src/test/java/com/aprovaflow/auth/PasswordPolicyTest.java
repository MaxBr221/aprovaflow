package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.BusinessRuleException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PasswordPolicyTest {

    @Test
    void acceptsEightCharsAndExactly72Utf8Bytes() {
        assertThatCode(() -> PasswordPolicy.validate("12345678")).doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("a".repeat(72))).doesNotThrowAnyException();
        // 'é' ocupa 2 bytes em UTF-8: 36 * 2 = 72 bytes exatos.
        assertThatCode(() -> PasswordPolicy.validate("é".repeat(36))).doesNotThrowAnyException();
    }

    @Test
    void rejectsNullBlankOrShorterThanEightChars() {
        assertThatThrownBy(() -> PasswordPolicy.validate(null))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> PasswordPolicy.validate("        "))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> PasswordPolicy.validate("1234567"))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void rejectsPasswordsExceeding72Utf8BytesIncludingMultibyte() {
        assertThatThrownBy(() -> PasswordPolicy.validate("a".repeat(73)))
                .isInstanceOf(BusinessRuleException.class);
        // 37 * 2 = 74 bytes UTF-8 (mesmo tendo apenas 37 caracteres).
        assertThatThrownBy(() -> PasswordPolicy.validate("é".repeat(37)))
                .isInstanceOf(BusinessRuleException.class);
    }
}
