package com.aprovaflow.billing;

import java.util.Locale;

public enum SubscriptionStatus {
    PENDING,
    ACTIVE,
    PAST_DUE,
    CANCELED,
    UNPAID;

    public static SubscriptionStatus fromStripeStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return PENDING;
        }
        return switch (rawStatus.trim().toLowerCase(Locale.ROOT)) {
            case "active", "trialing" -> ACTIVE;
            case "past_due" -> PAST_DUE;
            case "canceled", "incomplete_expired" -> CANCELED;
            case "unpaid" -> UNPAID;
            default -> PENDING;
        };
    }
}
