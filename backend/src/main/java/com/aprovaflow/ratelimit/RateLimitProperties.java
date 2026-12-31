package com.aprovaflow.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.security.rate-limit")
public record RateLimitProperties(
        boolean enabled,
        boolean trustProxyHeaders,
        int maxBuckets,
        RateLimitRule authLogin,
        RateLimitRule authSensitiveWrite,
        RateLimitRule billingWebhook,
        RateLimitRule billingCheckout,
        RateLimitRule ai) {

    public RateLimitProperties {
        if (maxBuckets <= 0) {
            throw new IllegalArgumentException("maxBuckets deve ser maior que zero.");
        }
        requireRule(authLogin, "authLogin");
        requireRule(authSensitiveWrite, "authSensitiveWrite");
        requireRule(billingWebhook, "billingWebhook");
        requireRule(billingCheckout, "billingCheckout");
        requireRule(ai, "ai");
    }

    private static void requireRule(RateLimitRule rule, String fieldName) {
        if (rule == null) {
            throw new IllegalArgumentException("regra " + fieldName + " é obrigatória.");
        }
    }
}
