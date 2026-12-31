package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Tag("unit")
class AuthActionTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");

    private final UserRepository userRepository = mock(UserRepository.class);
    private final AuthActionTokenRepository tokenRepository = mock(AuthActionTokenRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final RecordingEmailSender emailSender = new RecordingEmailSender();
    private final AuthMailProperties mailProperties = new AuthMailProperties(
            false,
            "no-reply@aprovaflow.local",
            "http://localhost:5173",
            "",
            587,
            "",
            "",
            true,
            true);
    private final AuthActionProperties actionProperties =
            new AuthActionProperties(Duration.ofHours(24), Duration.ofHours(1));
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final AuthActionTokenService service = new AuthActionTokenService(
            userRepository,
            tokenRepository,
            passwordEncoder,
            emailSender,
            mailProperties,
            actionProperties,
            clock);

    @Test
    void issuesVerificationTokenWithSha256HashRevokesPreviousTokensAndSendsLink() {
        User user = User.createLocal(
                "Maria Silva",
                "maria@example.com",
                passwordEncoder.encode("SenhaForte!2026"),
                NOW);
        when(tokenRepository.save(any(AuthActionToken.class))).thenAnswer(inv -> inv.getArgument(0));

        service.issueAndSendVerificationEmail(user);

        verify(tokenRepository).revokePendingByUserAndType(
                user.getId(), AuthActionType.EMAIL_VERIFICATION, NOW);

        var tokenCaptor = ArgumentCaptor.forClass(AuthActionToken.class);
        verify(tokenRepository).save(tokenCaptor.capture());
        AuthActionToken saved = tokenCaptor.getValue();

        assertThat(saved.getUserId()).isEqualTo(user.getId());
        assertThat(saved.getActionType()).isEqualTo(AuthActionType.EMAIL_VERIFICATION);
        assertThat(saved.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        assertThat(saved.getTokenHash()).matches("^[0-9a-f]{64}$");
        assertThat(saved.getConsumedAt()).isNull();
        assertThat(saved.getRevokedAt()).isNull();
        assertThat(saved.toString()).doesNotContain(saved.getTokenHash());

        assertThat(emailSender.verificationMessages).hasSize(1);
        AuthEmailMessage sent = emailSender.verificationMessages.getFirst();
        assertThat(sent.recipientEmail()).isEqualTo("maria@example.com");
        assertThat(sent.actionUrl()).startsWith("http://localhost:5173/verify-email?token=");
        String rawToken = extractQueryToken(sent.actionUrl());
        assertThat(rawToken).isNotBlank().isNotEqualTo(saved.getTokenHash());
        assertThat(sha256Hex(rawToken)).isEqualTo(saved.getTokenHash());
    }

    @Test
    void verifiesEmailOnceWithActiveTokenAndRejectsReuseExpiredRevokedOrInvalidToken() {
        User user = User.createLocal(
                "Maria Silva",
                "maria@example.com",
                passwordEncoder.encode("SenhaForte!2026"),
                NOW);
        String rawToken = "valid-verification-token-value";
        AuthActionToken activeToken = AuthActionToken.issue(
                user.getId(),
                AuthActionType.EMAIL_VERIFICATION,
                sha256Hex(rawToken),
                NOW.plus(Duration.ofHours(24)),
                NOW);

        when(tokenRepository.findByTokenHashAndActionType(
                        sha256Hex(rawToken), AuthActionType.EMAIL_VERIFICATION))
                .thenReturn(Optional.of(activeToken));
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        service.verifyEmail(rawToken);

        assertThat(user.isEmailVerified()).isTrue();
        assertThat(activeToken.getConsumedAt()).isEqualTo(NOW);
        verify(tokenRepository).saveAndFlush(activeToken);
        verify(tokenRepository).revokePendingByUserAndType(
                user.getId(), AuthActionType.EMAIL_VERIFICATION, NOW);

        // Reuso do mesmo token já consumido deve falhar de forma uniforme
        assertThatThrownBy(() -> service.verifyEmail(rawToken))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Link de verificação inválido ou expirado.");

        // Token revogado ou expirado
        AuthActionToken revokedToken = mock(AuthActionToken.class);
        when(revokedToken.isActiveAt(NOW)).thenReturn(false);
        when(tokenRepository.findByTokenHashAndActionType(
                        sha256Hex("revoked-token"), AuthActionType.EMAIL_VERIFICATION))
                .thenReturn(Optional.of(revokedToken));
        assertThatThrownBy(() -> service.verifyEmail("revoked-token"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Link de verificação inválido ou expirado.");

        AuthActionToken expiredToken = AuthActionToken.issue(
                user.getId(),
                AuthActionType.EMAIL_VERIFICATION,
                sha256Hex("expired-token"),
                NOW,
                NOW.minus(Duration.ofHours(24)));
        when(tokenRepository.findByTokenHashAndActionType(
                        sha256Hex("expired-token"), AuthActionType.EMAIL_VERIFICATION))
                .thenReturn(Optional.of(expiredToken));
        assertThatThrownBy(() -> service.verifyEmail("expired-token"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Link de verificação inválido ou expirado.");

        assertThatThrownBy(() -> service.verifyEmail("   "))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Link de verificação inválido ou expirado.");
    }

    @Test
    void resendsVerificationSilentlyIgnoringAlreadyVerifiedGoogleOrUnknownAccounts() {
        User unverifiedLocal = User.createLocal(
                "Maria", "maria@example.com", passwordEncoder.encode("SenhaForte!2026"), NOW);
        User verifiedLocal = User.createLocal(
                "Pedro", "pedro@example.com", passwordEncoder.encode("SenhaForte!2026"), NOW);
        verifiedLocal.markEmailVerified(NOW);
        User googleUser = User.createGoogle("Ana", "ana@example.com", NOW);

        when(userRepository.findById(unverifiedLocal.getId())).thenReturn(Optional.of(unverifiedLocal));
        when(userRepository.findById(verifiedLocal.getId())).thenReturn(Optional.of(verifiedLocal));
        when(userRepository.findByEmailIgnoreCase("maria@example.com")).thenReturn(Optional.of(unverifiedLocal));
        when(userRepository.findByEmailIgnoreCase("ana@example.com")).thenReturn(Optional.of(googleUser));
        when(userRepository.findByEmailIgnoreCase("naoexiste@example.com")).thenReturn(Optional.empty());
        when(tokenRepository.save(any(AuthActionToken.class))).thenAnswer(inv -> inv.getArgument(0));

        service.resendVerificationByUserId(verifiedLocal.getId());
        service.resendVerificationByEmail("ana@example.com");
        service.resendVerificationByEmail("naoexiste@example.com");
        assertThat(emailSender.verificationMessages).isEmpty();
        verify(tokenRepository, never()).save(any());

        service.resendVerificationByUserId(unverifiedLocal.getId());
        service.resendVerificationByEmail("  MARIA@EXAMPLE.COM ");
        assertThat(emailSender.verificationMessages).hasSize(2);
    }

    @Test
    void requestsAndResetsPasswordOnlyForLocalAccountsWithPolicyAndSingleUse() {
        User localUser = User.createLocal(
                "Maria", "maria@example.com", passwordEncoder.encode("SenhaAntiga!2026"), NOW);
        User googleUser = User.createGoogle("Ana", "ana@example.com", NOW);

        when(userRepository.findByEmailIgnoreCase("maria@example.com")).thenReturn(Optional.of(localUser));
        when(userRepository.findByEmailIgnoreCase("ana@example.com")).thenReturn(Optional.of(googleUser));
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        when(userRepository.findById(localUser.getId())).thenReturn(Optional.of(localUser));
        when(tokenRepository.save(any(AuthActionToken.class))).thenAnswer(inv -> inv.getArgument(0));

        // Conta Google e e-mail inexistente não geram token nem erro (anti-enumeração)
        service.requestPasswordReset("ana@example.com");
        service.requestPasswordReset("missing@example.com");
        assertThat(emailSender.resetMessages).isEmpty();

        service.requestPasswordReset("  MARIA@example.com ");
        assertThat(emailSender.resetMessages).hasSize(1);
        AuthEmailMessage sent = emailSender.resetMessages.getFirst();
        assertThat(sent.actionUrl()).startsWith("http://localhost:5173/reset-password?token=");
        String rawToken = extractQueryToken(sent.actionUrl());

        var tokenCaptor = ArgumentCaptor.forClass(AuthActionToken.class);
        verify(tokenRepository).save(tokenCaptor.capture());
        AuthActionToken savedToken = tokenCaptor.getValue();
        assertThat(savedToken.getActionType()).isEqualTo(AuthActionType.PASSWORD_RESET);
        assertThat(savedToken.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));

        when(tokenRepository.findByTokenHashAndActionType(
                        sha256Hex(rawToken), AuthActionType.PASSWORD_RESET))
                .thenReturn(Optional.of(savedToken));

        // Senha inválida pela PasswordPolicy não consome o token
        assertThatThrownBy(() -> service.resetPassword(rawToken, "curta"))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(savedToken.getConsumedAt()).isNull();

        service.resetPassword(rawToken, "SenhaNova!2026");
        assertThat(savedToken.getConsumedAt()).isEqualTo(NOW);
        assertThat(passwordEncoder.matches("SenhaNova!2026", localUser.getPasswordHash())).isTrue();
        verify(tokenRepository).saveAndFlush(savedToken);
        verify(tokenRepository, times(2)).revokePendingByUserAndType(
                localUser.getId(), AuthActionType.PASSWORD_RESET, NOW);

        assertThatThrownBy(() -> service.resetPassword(rawToken, "OutraSenha!2026"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Link de redefinição inválido ou expirado.");
    }

    private static String extractQueryToken(String url) {
        int index = url.indexOf("token=");
        return URLDecoder.decode(url.substring(index + "token=".length()), StandardCharsets.UTF_8);
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static final class RecordingEmailSender implements AuthEmailSender {
        private final List<AuthEmailMessage> verificationMessages = new ArrayList<>();
        private final List<AuthEmailMessage> resetMessages = new ArrayList<>();

        @Override
        public void sendVerificationEmail(AuthEmailMessage message) {
            verificationMessages.add(message);
        }

        @Override
        public void sendPasswordResetEmail(AuthEmailMessage message) {
            resetMessages.add(message);
        }
    }
}
