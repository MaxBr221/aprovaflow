package com.aprovaflow.ratelimit;

public record RateLimitDecision(
        boolean allowed,
        long remainingTokens,
        long retryAfterSeconds) {}
