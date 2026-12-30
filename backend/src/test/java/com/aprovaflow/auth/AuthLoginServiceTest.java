package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.UnauthorizedException;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

@Tag("unit")
class AuthLoginServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T20:00:00Z");
    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final JwtProperties jwtProperties = new JwtProperties(SECRET, Duration.ofHours(1), "aprovaflow-api");
    private final JwtConfig jwtConfig = new JwtConfig();
    private final JwtDecoder jwtDecoder = jwtConfig.jwtDecoder(jwtProperties, clock);
    private final AuthLoginService service = new AuthLoginService(
            userRepository,
            passwordEncoder,
            jwtConfig.jwtEncoder(jwtProperties),
            jwtProperties,
            clock);

    @Test
    void authenticatesLocalUserAndIssuesSignedJwtWithExpectedClaims() {
        String hash = passwordEncoder.encode("SenhaForte123");
        User user = User.createLocal("Maria Silva", "maria@example.com", hash, NOW);
        when(userRepository.findByEmailIgnoreCase("maria@example.com")).thenReturn(Optional.of(user));

        LoginResponse response = service.login(new LoginRequest("  MARIA@EXAMPLE.COM  ", "SenhaForte123"));

        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(3600L);
        assertThat(response.user().id()).isEqualTo(user.getId());
        assertThat(response.user().email()).isEqualTo("maria@example.com");

        Jwt decoded = jwtDecoder.decode(response.accessToken());
        assertThat(decoded.getSubject()).isEqualTo(user.getId().toString());
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("aprovaflow-api");
        assertThat(decoded.getIssuedAt()).isEqualTo(NOW);
        assertThat(decoded.getExpiresAt()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(decoded.getId()).isNotBlank();
    }

    @Test
    void throwsUniformUnauthorizedForUnknownEmailWrongPasswordOrGoogleAccount() {
        when(userRepository.findByEmailIgnoreCase("naoexiste@example.com")).thenReturn(Optional.empty());

        User localUser = User.createLocal(
                "Maria", "maria@example.com", passwordEncoder.encode("Correta123"), NOW);
        when(userRepository.findByEmailIgnoreCase("maria@example.com")).thenReturn(Optional.of(localUser));

        User googleUser = User.createGoogle("João", "joao@example.com", NOW);
        when(userRepository.findByEmailIgnoreCase("joao@example.com")).thenReturn(Optional.of(googleUser));

        assertThatThrownBy(() -> service.login(new LoginRequest("naoexiste@example.com", "Qualquer123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Credenciais inválidas.");
        assertThatThrownBy(() -> service.login(new LoginRequest("maria@example.com", "Errada123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Credenciais inválidas.");
        assertThatThrownBy(() -> service.login(new LoginRequest("joao@example.com", "Qualquer123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Credenciais inválidas.");
    }
}
