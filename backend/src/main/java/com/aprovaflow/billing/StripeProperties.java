package com.aprovaflow.billing;

import com.aprovaflow.common.exception.BusinessRuleException;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.billing.stripe")
public record StripeProperties(
        String secretKey,
        String webhookSecret,
        String priceId,
        String monthlyPriceId,
        String annualPriceId,
        String apiBaseUrl,
        String checkoutSuccessUrl,
        String checkoutCancelUrl,
        String portalReturnUrl,
        long webhookToleranceSeconds) {

    private static final String DEFAULT_API_BASE_URL = "https://api.stripe.com";
    private static final String DEFAULT_SUCCESS_URL = "http://localhost:5173/planos?checkout=success";
    private static final String DEFAULT_CANCEL_URL = "http://localhost:5173/planos?checkout=cancel";
    private static final String DEFAULT_PORTAL_RETURN_URL = "http://localhost:5173/planos";
    private static final long DEFAULT_TOLERANCE_SECONDS = 300L;

    public StripeProperties {
        secretKey = normalizeBlank(secretKey);
        webhookSecret = normalizeBlank(webhookSecret);
        priceId = normalizeBlank(priceId);
        monthlyPriceId = normalizeBlank(monthlyPriceId);
        annualPriceId = normalizeBlank(annualPriceId);
        apiBaseUrl = hasText(apiBaseUrl) ? apiBaseUrl.trim().replaceAll("/+$", "") : DEFAULT_API_BASE_URL;
        checkoutSuccessUrl = hasText(checkoutSuccessUrl) ? checkoutSuccessUrl.trim() : DEFAULT_SUCCESS_URL;
        checkoutCancelUrl = hasText(checkoutCancelUrl) ? checkoutCancelUrl.trim() : DEFAULT_CANCEL_URL;
        portalReturnUrl = hasText(portalReturnUrl) ? portalReturnUrl.trim() : DEFAULT_PORTAL_RETURN_URL;
        webhookToleranceSeconds = webhookToleranceSeconds > 0 ? webhookToleranceSeconds : DEFAULT_TOLERANCE_SECONDS;
    }

    public boolean isCheckoutConfigured() {
        return hasText(secretKey)
                && (hasText(priceId) || hasText(monthlyPriceId) || hasText(annualPriceId));
    }

    public boolean isPortalConfigured() {
        return hasText(secretKey);
    }

    public boolean isWebhookConfigured() {
        return hasText(webhookSecret);
    }

    /**
     * Resolve o Price ID do Stripe conforme o ciclo escolhido, usando {@code STRIPE_PRO_PRICE_ID}
     * como fallback para compatibilidade com ambientes que possuem apenas um preço configurado.
     */
    public String resolvePriceId(BillingCycle cycle) {
        BillingCycle target = cycle != null ? cycle : BillingCycle.ANNUAL;
        if (target == BillingCycle.MONTHLY) {
            if (hasText(monthlyPriceId)) {
                return monthlyPriceId;
            }
            if (hasText(priceId)) {
                return priceId;
            }
            throw new BusinessRuleException(
                    "Preço mensal do plano Pro não configurado no Stripe.");
        }
        if (hasText(annualPriceId)) {
            return annualPriceId;
        }
        if (hasText(priceId)) {
            return priceId;
        }
        throw new BusinessRuleException(
                "Preço anual do plano Pro não configurado no Stripe.");
    }

    @Override
    public String toString() {
        return "StripeProperties[secretKey=****, webhookSecret=****, priceId="
                + priceId
                + ", monthlyPriceId="
                + monthlyPriceId
                + ", annualPriceId="
                + annualPriceId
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
