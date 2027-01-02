package com.aprovaflow.billing;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.UnauthorizedException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class StripeWebhookVerifierTest {

    private static final Instant NOW = Instant.parse("2026-12-29T18:00:00Z");
    private static final String WEBHOOK_SECRET = "whsec_test_secret_1234567890";

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final StripeProperties properties = new StripeProperties(
            "sk_test_123",
            WEBHOOK_SECRET,
            "price_pro_123",
            "",
            "",
            "https://api.stripe.com",
            "http://localhost:5173/planos?checkout=success",
            "http://localhost:5173/planos?checkout=cancel",
            "http://localhost:5173/planos",
            300L);
    private final StripeWebhookVerifier verifier = new StripeWebhookVerifier(properties, clock);

    @Test
    void acceptsValidSignatureIncludingSecretRotationMultipleV1() throws Exception {
        String payload = "{\"id\":\"evt_123\",\"type\":\"checkout.session.completed\"}";
        long timestamp = NOW.minusSeconds(30).getEpochSecond();
        String validSig = sign(timestamp, payload, WEBHOOK_SECRET);
        String header = "t=" + timestamp + ",v1=deadbeef,v1=" + validSig;

        assertThatCode(() -> verifier.verify(header, payload))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsMissingExpiredTamperedAndWrongSecretSignaturesFailClosed() throws Exception {
        String payload = "{\"id\":\"evt_123\",\"type\":\"checkout.session.completed\"}";
        long validTimestamp = NOW.getEpochSecond();
        String validSig = sign(validTimestamp, payload, WEBHOOK_SECRET);

        assertThatThrownBy(() -> verifier.verify(null, payload))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> verifier.verify("t=" + validTimestamp, payload))
                .isInstanceOf(UnauthorizedException.class);

        // Payload adulterado
        assertThatThrownBy(() -> verifier.verify(
                "t=" + validTimestamp + ",v1=" + validSig,
                "{\"id\":\"evt_999\"}"))
                .isInstanceOf(UnauthorizedException.class);

        // Timestamp expirado (> 300s)
        long staleTimestamp = NOW.minusSeconds(301).getEpochSecond();
        String staleSig = sign(staleTimestamp, payload, WEBHOOK_SECRET);
        assertThatThrownBy(() -> verifier.verify("t=" + staleTimestamp + ",v1=" + staleSig, payload))
                .isInstanceOf(UnauthorizedException.class);

        // Webhook secret ausente no ambiente -> fail-closed
        StripeProperties unconfigured = new StripeProperties(
                "", "", "", "", "", "https://api.stripe.com", "http://localhost:5173", "http://localhost:5173", "http://localhost:5173/planos", 300L);
        StripeWebhookVerifier failClosedVerifier = new StripeWebhookVerifier(unconfigured, clock);
        assertThatThrownBy(() -> failClosedVerifier.verify("t=" + validTimestamp + ",v1=" + validSig, payload))
                .isInstanceOf(UnauthorizedException.class);
    }

    private static String sign(long timestamp, String payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}
