package com.aprovaflow.auth;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.UnauthorizedException;
import com.aprovaflow.user.AuthProvider;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthActionTokenService {

    private static final String INVALID_VERIFICATION_LINK = "Link de verificação inválido ou expirado.";
    private static final String INVALID_RESET_LINK = "Link de redefinição inválido ou expirado.";
    private static final int TOKEN_BYTE_LENGTH = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final AuthActionTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthEmailSender emailSender;
    private final AuthMailProperties mailProperties;
    private final AuthActionProperties actionProperties;
    private final Clock clock;

    public AuthActionTokenService(
            UserRepository userRepository,
            AuthActionTokenRepository tokenRepository,
            PasswordEncoder passwordEncoder,
            AuthEmailSender emailSender,
            AuthMailProperties mailProperties,
            AuthActionProperties actionProperties,
            Clock clock) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailSender = emailSender;
        this.mailProperties = mailProperties;
        this.actionProperties = actionProperties;
        this.clock = clock;
    }

    @Transactional
    public void issueAndSendVerificationEmail(User user) {
        issueAndSendToken(
                user,
                AuthActionType.EMAIL_VERIFICATION,
                actionProperties.emailVerificationTtl(),
                "/verify-email",
                emailSender::sendVerificationEmail);
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        Instant now = clock.instant();
        AuthActionToken token = requireActiveToken(
                rawToken, AuthActionType.EMAIL_VERIFICATION, now, INVALID_VERIFICATION_LINK);

        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new BusinessRuleException(INVALID_VERIFICATION_LINK));

        token.consume(now);
        user.markEmailVerified(now);
        tokenRepository.saveAndFlush(token);
        userRepository.save(user);
        tokenRepository.revokePendingByUserAndType(
                user.getId(), AuthActionType.EMAIL_VERIFICATION, now);
    }

    @Transactional
    public void resendVerificationByUserId(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Sessão inválida ou expirada."));
        if (user.getAuthProvider() == AuthProvider.LOCAL && !user.isEmailVerified()) {
            issueAndSendVerificationEmail(user);
        }
    }

    @Transactional
    public void resendVerificationByEmail(String rawEmail) {
        String normalizedEmail = normalizeEmail(rawEmail);
        if (normalizedEmail.isEmpty()) {
            return;
        }
        userRepository.findByEmailIgnoreCase(normalizedEmail)
                .filter(user -> user.getAuthProvider() == AuthProvider.LOCAL && !user.isEmailVerified())
                .ifPresent(this::issueAndSendVerificationEmail);
    }

    @Transactional
    public void requestPasswordReset(String rawEmail) {
        String normalizedEmail = normalizeEmail(rawEmail);
        if (normalizedEmail.isEmpty()) {
            return;
        }
        userRepository.findByEmailIgnoreCase(normalizedEmail)
                .filter(user -> user.getAuthProvider() == AuthProvider.LOCAL)
                .ifPresent(user -> issueAndSendToken(
                        user,
                        AuthActionType.PASSWORD_RESET,
                        actionProperties.passwordResetTtl(),
                        "/reset-password",
                        emailSender::sendPasswordResetEmail));
    }

    @Transactional
    public void resetPassword(String rawToken, String rawNewPassword) {
        PasswordPolicy.validate(rawNewPassword);

        Instant now = clock.instant();
        AuthActionToken token = requireActiveToken(
                rawToken, AuthActionType.PASSWORD_RESET, now, INVALID_RESET_LINK);

        User user = userRepository.findById(token.getUserId())
                .filter(found -> found.getAuthProvider() == AuthProvider.LOCAL)
                .orElseThrow(() -> new BusinessRuleException(INVALID_RESET_LINK));

        String newHash = passwordEncoder.encode(rawNewPassword);
        user.resetLocalPassword(newHash, now);
        token.consume(now);
        tokenRepository.saveAndFlush(token);
        userRepository.save(user);
        tokenRepository.revokePendingByUserAndType(
                user.getId(), AuthActionType.PASSWORD_RESET, now);
    }

    private void issueAndSendToken(
            User user,
            AuthActionType actionType,
            Duration ttl,
            String frontendPath,
            Consumer<AuthEmailMessage> dispatcher) {
        Objects.requireNonNull(user, "user não pode ser nulo");
        Instant now = clock.instant();
        tokenRepository.revokePendingByUserAndType(user.getId(), actionType, now);

        String rawToken = generateRawToken();
        Instant expiresAt = now.plus(ttl);
        AuthActionToken token = AuthActionToken.issue(
                user.getId(),
                actionType,
                sha256Hex(rawToken),
                expiresAt,
                now);
        tokenRepository.save(token);

        String url = buildActionUrl(frontendPath, rawToken);
        dispatcher.accept(new AuthEmailMessage(user.getEmail(), user.getName(), url, expiresAt));
    }

    private AuthActionToken requireActiveToken(
            String rawToken,
            AuthActionType actionType,
            Instant now,
            String errorMessage) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessRuleException(errorMessage);
        }
        String hash = sha256Hex(rawToken.trim());
        AuthActionToken token = tokenRepository.findByTokenHashAndActionType(hash, actionType)
                .orElseThrow(() -> new BusinessRuleException(errorMessage));
        if (!token.isActiveAt(now)) {
            throw new BusinessRuleException(errorMessage);
        }
        return token;
    }

    private String buildActionUrl(String path, String rawToken) {
        return mailProperties.frontendBaseUrl()
                + path
                + "?token="
                + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
    }

    private static String normalizeEmail(String rawEmail) {
        return rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
    }

    private static String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponível na JVM.", ex);
        }
    }
}
