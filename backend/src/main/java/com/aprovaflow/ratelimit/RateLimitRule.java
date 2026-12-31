package com.aprovaflow.ratelimit;

import java.time.Duration;

public record RateLimitRule(long capacity, Duration refillPeriod) {

    public RateLimitRule {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity deve ser maior que zero.");
        }
        if (refillPeriod == null || refillPeriod.isZero() || refillPeriod.isNegative()) {
            throw new IllegalArgumentException("refillPeriod deve ser positivo.");
        }
    }

    public long nanosPerToken() {
        return Math.max(1L, refillPeriod.toNanos() / capacity);
    }
}
