package com.aprovaflow.billing;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.billing.stripe")
public record StripeProperties(
        String secretKey,
        String webhookSecret,
        String priceId,
        String apiBaseUrl,
        String checkoutSuccessUrl,
        String checkoutCancelUrl,
        long webhookToleranceSeconds) {

    private static final String DEFAULT_API_BASE_URL = "https://api.stripe.com";
    private static final String DEFAULT_SUCCESS_URL = "http://localhost:5173/editais?checkout=success";
    private static final String DEFAULT_CANCEL_URL = "http://localhost:5173/editais?checkout=cancel";
    private static final long DEFAULT_TOLERANCE_SECONDS = 300L;

    public StripeProperties {
        secretKey = normalizeBlank(secretKey);
        webhookSecret = normalizeBlank(webhookSecret);
        priceId = normalizeBlank(priceId);
        apiBaseUrl = hasText(apiBaseUrl) ? apiBaseUrl.trim().replaceAll("/+$", "") : DEFAULT_API_BASE_URL;
        checkoutSuccessUrl = hasText(checkoutSuccessUrl) ? checkoutSuccessUrl.trim() : DEFAULT_SUCCESS_URL;
        checkoutCancelUrl = hasText(checkoutCancelUrl) ? checkoutCancelUrl.trim() : DEFAULT_CANCEL_URL;
        webhookToleranceSeconds = webhookToleranceSeconds > 0 ? webhookToleranceSeconds : DEFAULT_TOLERANCE_SECONDS;
    }

    public boolean isCheckoutConfigured() {
        return hasText(secretKey) && hasText(priceId);
    }

    public boolean isWebhookConfigured() {
        return hasText(webhookSecret);
    }

    @Override
    public String toString() {
        return "StripeProperties[secretKey=****, webhookSecret=****, priceId="
                + priceId
                + ", apiBaseUrl="
                + apiBaseUrl
                + "]";
    }

    private static String normalizeBlank(String value) {
        return hasText(value) ? value.trim() : "";
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
