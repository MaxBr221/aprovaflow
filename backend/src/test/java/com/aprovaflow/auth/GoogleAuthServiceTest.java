package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.ConflictException;
import com.aprovaflow.user.AuthProvider;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

@Tag("unit")
class GoogleAuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T20:00:00Z");
    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final GoogleIdTokenVerifier googleVerifier = mock(GoogleIdTokenVerifier.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final JwtProperties jwtProperties = new JwtProperties(SECRET, Duration.ofHours(1), "aprovaflow-api");
    private final JwtConfig jwtConfig = new JwtConfig();
    private final JwtDecoder appJwtDecoder = jwtConfig.jwtDecoder(jwtProperties, clock);
    private final AuthLoginService authLoginService = new AuthLoginService(
            userRepository,
            new BCryptPasswordEncoder(),
            jwtConfig.jwtEncoder(jwtProperties),
            jwtProperties,
            clock);
    private final GoogleAuthService service = new GoogleAuthService(
            googleVerifier,
            userRepository,
            authLoginService,
            clock);

    @Test
    void autoCreatesGoogleUserOnFirstLoginAndIssuesApplicationJwt() {
        when(googleVerifier.verify("google-id-token"))
                .thenReturn(new VerifiedGoogleUser("sub-123", "novo@example.com", "Novo Estudante"));
        when(userRepository.findByEmailIgnoreCase("novo@example.com")).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        LoginResponse response = service.authenticate(new GoogleLoginRequest("google-id-token"));

        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(3600L);
        assertThat(response.user().email()).isEqualTo("novo@example.com");
        assertThat(response.user().name()).isEqualTo("Novo Estudante");
        assertThat(response.user().authProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(response.user().planType()).isEqualTo(PlanType.FREE);

        Jwt decoded = appJwtDecoder.decode(response.accessToken());
        assertThat(decoded.getSubject()).isEqualTo(response.user().id().toString());
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("aprovaflow-api");
    }

    @Test
    void reusesExistingGoogleUserWithoutSavingAgain() {
        User existing = User.createGoogle("João Google", "joao@example.com", NOW.minusSeconds(86400));
        when(googleVerifier.verify("google-id-token"))
                .thenReturn(new VerifiedGoogleUser("sub-456", "joao@example.com", "João Atualizado"));
        when(userRepository.findByEmailIgnoreCase("joao@example.com")).thenReturn(Optional.of(existing));

        LoginResponse response = service.authenticate(new GoogleLoginRequest("google-id-token"));

        assertThat(response.user().id()).isEqualTo(existing.getId());
        assertThat(response.user().name()).isEqualTo("João Google");
        assertThat(response.user().authProvider()).isEqualTo(AuthProvider.GOOGLE);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsWith409ConflictWhenEmailBelongsToLocalAccount() {
        User localUser = User.createLocal(
                "Maria Local",
                "maria@example.com",
                "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy",
                NOW);
        when(googleVerifier.verify("google-id-token"))
                .thenReturn(new VerifiedGoogleUser("sub-789", "maria@example.com", "Maria Google"));
        when(userRepository.findByEmailIgnoreCase("maria@example.com")).thenReturn(Optional.of(localUser));

        assertThatThrownBy(() -> service.authenticate(new GoogleLoginRequest("google-id-token")))
                .isInstanceOf(ConflictException.class);

        verify(userRepository, never()).saveAndFlush(any());
    }
}
