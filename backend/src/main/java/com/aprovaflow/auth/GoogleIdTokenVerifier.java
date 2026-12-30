package com.aprovaflow.auth;

import com.aprovaflow.common.exception.UnauthorizedException;
import com.aprovaflow.user.User;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

public class GoogleIdTokenVerifier {

    private static final Set<String> ALLOWED_ISSUERS =
            Set.of("https://accounts.google.com", "accounts.google.com");
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);
    private static final String INVALID_GOOGLE_TOKEN = "Token do Google inválido ou expirado.";

    private final JwtDecoder jwtDecoder;
    private final GoogleAuthProperties properties;

    private GoogleIdTokenVerifier(JwtDecoder jwtDecoder, GoogleAuthProperties properties) {
        this.jwtDecoder = jwtDecoder;
        this.properties = properties;
    }

    public static GoogleIdTokenVerifier create(
            NimbusJwtDecoder decoder,
            GoogleAuthProperties properties,
            Clock clock) {
        decoder.setClaimSetConverter(MappedJwtClaimSetConverter.withDefaults(
                Map.of(JwtClaimNames.ISS, claim -> claim == null ? null : claim.toString())));

        JwtTimestampValidator timestampValidator = new JwtTimestampValidator(CLOCK_SKEW);
        timestampValidator.setClock(clock);

        OAuth2TokenValidator<Jwt> claimsValidator = jwt -> {
            if (jwt.getExpiresAt() == null) {
                return failure("missing_exp", "O idToken do Google deve possuir exp.");
            }
            String issuer = jwt.getClaimAsString(JwtClaimNames.ISS);
            if (issuer == null || !ALLOWED_ISSUERS.contains(issuer)) {
                return failure("invalid_iss", "Emissor do idToken do Google inválido.");
            }
            List<String> audience = jwt.getAudience();
            if (audience == null || !audience.contains(properties.clientId())) {
                return failure("invalid_aud", "Audiência do idToken do Google inválida.");
            }
            return OAuth2TokenValidatorResult.success();
        };

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestampValidator, claimsValidator));
        return new GoogleIdTokenVerifier(decoder, properties);
    }

    public VerifiedGoogleUser verify(String rawIdToken) {
        if (!properties.isConfigured()) {
            throw new UnauthorizedException("Login com Google não está configurado.");
        }
        if (rawIdToken == null || rawIdToken.isBlank()) {
            throw new UnauthorizedException(INVALID_GOOGLE_TOKEN);
        }

        final Jwt jwt;
        try {
            jwt = jwtDecoder.decode(rawIdToken.trim());
        } catch (JwtException | IllegalArgumentException ex) {
            throw new UnauthorizedException(INVALID_GOOGLE_TOKEN);
        }

        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new UnauthorizedException(INVALID_GOOGLE_TOKEN);
        }

        String rawEmail = jwt.getClaimAsString("email");
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new UnauthorizedException(INVALID_GOOGLE_TOKEN);
        }
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);

        if (!isEmailVerified(jwt.getClaim("email_verified"))) {
            throw new UnauthorizedException("O e-mail da conta Google não está verificado.");
        }

        String name = resolveDisplayName(jwt.getClaimAsString("name"), email);
        return new VerifiedGoogleUser(subject.trim(), email, name);
    }

    private static boolean isEmailVerified(Object rawClaim) {
        if (rawClaim instanceof Boolean verified) {
            return verified;
        }
        if (rawClaim instanceof String text) {
            return "true".equalsIgnoreCase(text.trim());
        }
        return false;
    }

    private static String resolveDisplayName(String rawName, String normalizedEmail) {
        String candidate = rawName == null ? "" : rawName.trim();
        if (candidate.isEmpty()) {
            int atIndex = normalizedEmail.indexOf('@');
            candidate = atIndex > 0 ? normalizedEmail.substring(0, atIndex) : normalizedEmail;
        }
        if (candidate.length() > User.MAX_NAME_LENGTH) {
            candidate = candidate.substring(0, User.MAX_NAME_LENGTH).trim();
        }
        return candidate;
    }

    private static OAuth2TokenValidatorResult failure(String code, String description) {
        return OAuth2TokenValidatorResult.failure(new OAuth2Error(code, description, null));
    }
}
