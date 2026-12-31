package com.aprovaflow.ai;

import com.aprovaflow.user.PlanType;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.ai")
public record AiProperties(
        boolean enabled,
        String apiKey,
        String apiBaseUrl,
        String apiRevision,
        String freeModel,
        String proModel,
        String fallbackModel,
        Duration timeout,
        Duration pendingReservationTtl,
        int freeMonthlyExtractions,
        int freeMonthlyAnalyses,
        int proMonthlyExtractions,
        int proMonthlyAnalyses) {

    private static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com";
    private static final String DEFAULT_REVISION = "2026-05-20";
    private static final String DEFAULT_FREE_MODEL = "gemini-3.5-flash-lite";
    private static final String DEFAULT_PRO_MODEL = "gemini-3.8-flash";
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration DEFAULT_PENDING_TTL = Duration.ofMinutes(3);

    public AiProperties {
        apiKey = apiKey == null ? "" : apiKey.trim();
        apiBaseUrl = normalizeBaseUrl(apiBaseUrl);
        apiRevision = defaultIfBlank(apiRevision, DEFAULT_REVISION);
        freeModel = defaultIfBlank(freeModel, DEFAULT_FREE_MODEL);
        proModel = defaultIfBlank(proModel, DEFAULT_PRO_MODEL);
        fallbackModel = fallbackModel == null ? "" : fallbackModel.trim();
        timeout = requirePositiveDuration(timeout, DEFAULT_TIMEOUT, "timeout");
        pendingReservationTtl = requirePositiveDuration(
                pendingReservationTtl,
                DEFAULT_PENDING_TTL,
                "pendingReservationTtl");
        if (pendingReservationTtl.compareTo(timeout) < 0) {
            throw new IllegalArgumentException(
                    "pendingReservationTtl deve ser maior ou igual a timeout.");
        }
        requireNonNegative(freeMonthlyExtractions, "freeMonthlyExtractions");
        requireNonNegative(freeMonthlyAnalyses, "freeMonthlyAnalyses");
        requireNonNegative(proMonthlyExtractions, "proMonthlyExtractions");
        requireNonNegative(proMonthlyAnalyses, "proMonthlyAnalyses");
    }

    public boolean hasApiKey() {
        return !apiKey.isEmpty();
    }

    public boolean hasFallbackModel() {
        return !fallbackModel.isEmpty();
    }

    public AiModelSelection modelSelectionFor(PlanType planType) {
        if (planType == null) {
            throw new IllegalArgumentException("planType é obrigatório.");
        }
        return switch (planType) {
            case FREE -> new AiModelSelection(AiModelTier.ECONOMIC, freeModel);
            case PRO -> new AiModelSelection(AiModelTier.STANDARD, proModel);
        };
    }

    public int monthlyLimitFor(PlanType planType, AiOperation operation) {
        if (planType == null || operation == null) {
            throw new IllegalArgumentException("planType e operation são obrigatórios.");
        }
        return switch (planType) {
            case FREE -> switch (operation) {
                case EDITAL_EXTRACTION -> freeMonthlyExtractions;
                case ANALYSIS -> freeMonthlyAnalyses;
            };
            case PRO -> switch (operation) {
                case EDITAL_EXTRACTION -> proMonthlyExtractions;
                case ANALYSIS -> proMonthlyAnalyses;
            };
        };
    }

    public String redactSecret(String raw) {
        if (raw == null || raw.isBlank() || !hasApiKey()) {
            return raw;
        }
        return raw.replace(apiKey, "[REDACTED]");
    }

    @Override
    public String toString() {
        return "AiProperties{enabled=" + enabled
                + ", apiKey='[REDACTED]'"
                + ", apiBaseUrl='" + apiBaseUrl + "'"
                + ", apiRevision='" + apiRevision + "'"
                + ", freeModel='" + freeModel + "'"
                + ", proModel='" + proModel + "'"
                + ", fallbackModel='" + fallbackModel + "'"
                + ", timeout=" + timeout
                + ", pendingReservationTtl=" + pendingReservationTtl
                + ", freeMonthlyExtractions=" + freeMonthlyExtractions
                + ", freeMonthlyAnalyses=" + freeMonthlyAnalyses
                + ", proMonthlyExtractions=" + proMonthlyExtractions
                + ", proMonthlyAnalyses=" + proMonthlyAnalyses
                + "}";
    }

    private static String normalizeBaseUrl(String raw) {
        String candidate = defaultIfBlank(raw, DEFAULT_BASE_URL);
        while (candidate.endsWith("/")) {
            candidate = candidate.substring(0, candidate.length() - 1);
        }
        URI uri = URI.create(candidate);
        String scheme = uri.getScheme();
        if (scheme == null || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("apiBaseUrl deve usar protocolo HTTP ou HTTPS.");
        }
        return candidate;
    }

    private static String defaultIfBlank(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return raw.trim();
    }

    private static Duration requirePositiveDuration(Duration value, Duration fallback, String fieldName) {
        Duration resolved = value == null ? fallback : value;
        if (resolved.isZero() || resolved.isNegative()) {
            throw new IllegalArgumentException(fieldName + " deve ser maior que zero.");
        }
        return resolved;
    }

    private static void requireNonNegative(int value, String fieldName) {
        if (value < 0) {
            throw new IllegalArgumentException(fieldName + " não pode ser negativo.");
        }
    }
}
