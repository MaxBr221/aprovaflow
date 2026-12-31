package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ConflictException;
import com.aprovaflow.user.AuthProvider;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Tag("unit")
class AuthRegistrationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T19:00:00Z");

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final AuthActionTokenService actionTokenService = mock(AuthActionTokenService.class);
    private final AuthRegistrationService service =
            new AuthRegistrationService(userRepository, passwordEncoder, actionTokenService, clock);

    @Test
    void registersLocalUserWithBcryptHashAndNormalizedEmail() {
        when(userRepository.existsByEmailIgnoreCase("maria@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        RegisteredUserResponse response = service.register(
                new RegisterRequest("  Maria Silva  ", "  MARIA@EXAMPLE.COM  ", "SenhaSegura123"));

        assertThat(response.id()).isNotNull();
        assertThat(response.name()).isEqualTo("Maria Silva");
        assertThat(response.email()).isEqualTo("maria@example.com");
        assertThat(response.authProvider()).isEqualTo(AuthProvider.LOCAL);
        assertThat(response.planType()).isEqualTo(PlanType.FREE);
        assertThat(response.weeklyGoalMinutes()).isEqualTo(600);
        assertThat(response.currentStreakDays()).isZero();
        assertThat(response.createdAt()).isEqualTo(NOW);

        var captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getPasswordHash()).isNotEqualTo("SenhaSegura123");
        assertThat(passwordEncoder.matches("SenhaSegura123", saved.getPasswordHash())).isTrue();
        verify(actionTokenService).issueAndSendVerificationEmail(saved);
    }

    @Test
    void throwsConflictWhenEmailAlreadyExists() {
        when(userRepository.existsByEmailIgnoreCase("maria@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(
                new RegisterRequest("Maria", "MARIA@example.com", "SenhaSegura123")))
                .isInstanceOf(ConflictException.class);

        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsMultibytePasswordOver72Utf8Bytes() {
        assertThatThrownBy(() -> service.register(
                new RegisterRequest("Maria", "maria@example.com", "é".repeat(37))))
                .isInstanceOf(BusinessRuleException.class);

        verify(userRepository, never()).saveAndFlush(any());
    }
}
