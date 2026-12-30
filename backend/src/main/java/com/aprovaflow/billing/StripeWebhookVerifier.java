package com.aprovaflow.billing;

import com.aprovaflow.common.exception.UnauthorizedException;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
public class StripeWebhookVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final String INVALID_SIGNATURE_MSG = "Assinatura do webhook Stripe inválida.";

    private final StripeProperties properties;
    private final Clock clock;

    public StripeWebhookVerifier(StripeProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public void verify(String signatureHeader, String rawPayload) {
        if (!properties.isWebhookConfigured()) {
            throw new UnauthorizedException("Webhook Stripe não configurado.");
        }
        if (signatureHeader == null || signatureHeader.isBlank() || rawPayload == null) {
            throw new UnauthorizedException(INVALID_SIGNATURE_MSG);
        }

        Long timestamp = null;
        List<String> signatures = new ArrayList<>();

        for (String part : signatureHeader.split(",")) {
            String trimmed = part.trim();
            int eqIndex = trimmed.indexOf('=');
            if (eqIndex <= 0 || eqIndex == trimmed.length() - 1) {
                continue;
            }
            String key = trimmed.substring(0, eqIndex).trim();
            String value = trimmed.substring(eqIndex + 1).trim();
            if ("t".equals(key)) {
                timestamp = parseTimestamp(value);
            } else if ("v1".equals(key)) {
                signatures.add(value);
            }
        }

        if (timestamp == null || signatures.isEmpty()) {
            throw new UnauthorizedException(INVALID_SIGNATURE_MSG);
        }

        long nowEpochSeconds = clock.instant().getEpochSecond();
        if (Math.abs(nowEpochSeconds - timestamp) > properties.webhookToleranceSeconds()) {
            throw new UnauthorizedException("Assinatura do webhook Stripe expirada.");
        }

        byte[] expectedBytes = computeHmacBytes(timestamp + "." + rawPayload, properties.webhookSecret());
        for (String candidateHex : signatures) {
            byte[] candidateBytes = decodeHexSafe(candidateHex);
            if (candidateBytes != null && MessageDigest.isEqual(expectedBytes, candidateBytes)) {
                return;
            }
        }

        throw new UnauthorizedException(INVALID_SIGNATURE_MSG);
    }

    private static Long parseTimestamp(String rawTimestamp) {
        try {
            return Long.parseLong(rawTimestamp);
        } catch (NumberFormatException ex) {
            throw new UnauthorizedException(INVALID_SIGNATURE_MSG);
        }
    }

    private static byte[] computeHmacBytes(String signedPayload, String secret) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
            return mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("Falha ao calcular HMAC-SHA256.", ex);
        }
    }

    private static byte[] decodeHexSafe(String hex) {
        try {
            return HexFormat.of().parseHex(hex);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
