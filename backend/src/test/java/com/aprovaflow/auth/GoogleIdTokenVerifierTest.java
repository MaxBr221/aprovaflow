package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.UnauthorizedException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

@Tag("unit")
class GoogleIdTokenVerifierTest {

    private static final Instant NOW = Instant.parse("2026-12-26T20:00:00Z");
    private static final String CLIENT_ID = "1234567890-abc.apps.googleusercontent.com";
    private static final String JWK_URI = "https://www.googleapis.com/oauth2/v3/certs";

    private static RSAKey trustedRsaKey;
    private static RSAKey untrustedRsaKey;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @BeforeAll
    static void generateKeys() throws Exception {
        trustedRsaKey = new RSAKeyGenerator(2048).keyID("google-key-1").generate();
        untrustedRsaKey = new RSAKeyGenerator(2048).keyID("attacker-key").generate();
    }

    @Test
    void verifiesValidTokenForBothGoogleIssuersAndExtractsClaims() throws Exception {
        GoogleIdTokenVerifier verifier = buildVerifier(CLIENT_ID);

        String httpsIssuerToken = signToken(
                trustedRsaKey,
                "https://accounts.google.com",
                List.of(CLIENT_ID),
                NOW.plusSeconds(3600),
                "google-sub-1",
                "Maria.Google@Example.com",
                true,
                "  Maria Google  ");

        VerifiedGoogleUser user1 = verifier.verify(httpsIssuerToken);
        assertThat(user1.subject()).isEqualTo("google-sub-1");
        assertThat(user1.email()).isEqualTo("maria.google@example.com");
        assertThat(user1.name()).isEqualTo("Maria Google");

        String bareIssuerToken = signToken(
                trustedRsaKey,
                "accounts.google.com",
                List.of(CLIENT_ID),
                NOW.plusSeconds(3600),
                "google-sub-2",
                "joao@example.com",
                true,
                null);

        VerifiedGoogleUser user2 = verifier.verify(bareIssuerToken);
        assertThat(user2.subject()).isEqualTo("google-sub-2");
        assertThat(user2.email()).isEqualTo("joao@example.com");
        assertThat(user2.name()).isEqualTo("joao");
    }

    @Test
    void rejectsWrongSignatureWrongAudienceWrongIssuerOrExpiredToken() throws Exception {
        GoogleIdTokenVerifier verifier = buildVerifier(CLIENT_ID);

        String wrongSignature = signToken(
                untrustedRsaKey,
                "https://accounts.google.com",
                List.of(CLIENT_ID),
                NOW.plusSeconds(3600),
                "sub-1",
                "maria@example.com",
                true,
                "Maria");

        String wrongAudience = signToken(
                trustedRsaKey,
                "https://accounts.google.com",
                List.of("other-client.apps.googleusercontent.com"),
                NOW.plusSeconds(3600),
                "sub-1",
                "maria@example.com",
                true,
                "Maria");

        String wrongIssuer = signToken(
                trustedRsaKey,
                "https://evil.example.com",
                List.of(CLIENT_ID),
                NOW.plusSeconds(3600),
                "sub-1",
                "maria@example.com",
                true,
                "Maria");

        String expiredToken = signToken(
                trustedRsaKey,
                "https://accounts.google.com",
                List.of(CLIENT_ID),
                NOW.minusSeconds(120),
                "sub-1",
                "maria@example.com",
                true,
                "Maria");

        String missingExpiration = signToken(
                trustedRsaKey,
                "https://accounts.google.com",
                List.of(CLIENT_ID),
                null,
                "sub-1",
                "maria@example.com",
                true,
                "Maria");

        assertThatThrownBy(() -> verifier.verify(wrongSignature))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> verifier.verify(wrongAudience))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> verifier.verify(wrongIssuer))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> verifier.verify(expiredToken))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> verifier.verify(missingExpiration))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void rejectsUnverifiedEmailMissingEmailOrUnconfiguredClientId() throws Exception {
        GoogleIdTokenVerifier verifier = buildVerifier(CLIENT_ID);

        String unverifiedEmail = signToken(
                trustedRsaKey,
                "https://accounts.google.com",
                List.of(CLIENT_ID),
                NOW.plusSeconds(3600),
                "sub-1",
                "maria@example.com",
                false,
                "Maria");

        String missingEmail = signToken(
                trustedRsaKey,
                "https://accounts.google.com",
                List.of(CLIENT_ID),
                NOW.plusSeconds(3600),
                "sub-1",
                null,
                true,
                "Maria");

        String validToken = signToken(
                trustedRsaKey,
                "https://accounts.google.com",
                List.of(CLIENT_ID),
                NOW.plusSeconds(3600),
                "sub-1",
                "maria@example.com",
                true,
                "Maria");

        GoogleIdTokenVerifier unconfiguredVerifier = buildVerifier("   ");

        assertThatThrownBy(() -> verifier.verify(unverifiedEmail))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> verifier.verify(missingEmail))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> verifier.verify("   "))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> unconfiguredVerifier.verify(validToken))
                .isInstanceOf(UnauthorizedException.class);
    }

    private GoogleIdTokenVerifier buildVerifier(String clientId) throws Exception {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(trustedRsaKey.toRSAPublicKey()).build();
        GoogleAuthProperties properties = new GoogleAuthProperties(clientId, JWK_URI);
        return GoogleIdTokenVerifier.create(decoder, properties, clock);
    }

    private String signToken(
            RSAKey signingKey,
            String issuer,
            List<String> audience,
            Instant expiresAt,
            String subject,
            String email,
            Boolean emailVerified,
            String name) throws Exception {
        JWTClaimsSet.Builder builder = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience(audience)
                .subject(subject)
                .issueTime(Date.from(NOW));
        if (expiresAt != null) {
            builder.expirationTime(Date.from(expiresAt));
        }
        if (email != null) {
            builder.claim("email", email);
        }
        if (emailVerified != null) {
            builder.claim("email_verified", emailVerified);
        }
        if (name != null) {
            builder.claim("name", name);
        }

        SignedJWT signedJWT = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build(),
                builder.build());
        signedJWT.sign(new RSASSASigner(signingKey));
        return signedJWT.serialize();
    }
}
