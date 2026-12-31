package com.aprovaflow.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryTokenBucketRateLimitService implements RateLimitService {

    private final Clock clock;
    private final int maxBuckets;
    private final ConcurrentHashMap<String, BucketState> buckets = new ConcurrentHashMap<>();

    public InMemoryTokenBucketRateLimitService(Clock clock, int maxBuckets) {
        this.clock = Objects.requireNonNull(clock, "clock não pode ser nulo");
        if (maxBuckets <= 0) {
            throw new IllegalArgumentException("maxBuckets deve ser maior que zero.");
        }
        this.maxBuckets = maxBuckets;
    }

    @Override
    public RateLimitDecision tryConsume(String bucketName, String key, RateLimitRule rule) {
        if (bucketName == null || bucketName.isBlank()) {
            throw new IllegalArgumentException("bucketName é obrigatório.");
        }
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("key é obrigatória.");
        }
        Objects.requireNonNull(rule, "rule não pode ser nula");

        String compositeKey = bucketName.trim() + ":" + key.trim();
        Instant now = clock.instant();

        BucketState state = buckets.get(compositeKey);
        if (state == null) {
            state = createBucketAtomically(compositeKey, rule, now);
        }

        return state.tryConsume(rule, now);
    }

    int trackedBucketCount() {
        return buckets.size();
    }

    private synchronized BucketState createBucketAtomically(
            String compositeKey, RateLimitRule rule, Instant now) {
        BucketState existing = buckets.get(compositeKey);
        if (existing != null) {
            return existing;
        }
        evictIfNeeded(now);
        BucketState created = new BucketState(rule.capacity(), now);
        buckets.put(compositeKey, created);
        return created;
    }

    private void evictIfNeeded(Instant now) {
        if (buckets.size() < maxBuckets) {
            return;
        }
        buckets.entrySet().removeIf(entry -> entry.getValue().isIdleFull(now));
        while (buckets.size() >= maxBuckets) {
            String oldestKey = buckets.entrySet().stream()
                    .min(Comparator.comparing(entry -> entry.getValue().lastAccessAt()))
                    .map(Map.Entry::getKey)
                    .orElse(null);
            if (oldestKey == null) {
                break;
            }
            buckets.remove(oldestKey);
        }
    }

    private static final class BucketState {
        private long tokens;
        private Instant lastRefillAt;
        private Instant lastAccessAt;
        private RateLimitRule lastRule;

        private BucketState(long initialTokens, Instant now) {
            this.tokens = initialTokens;
            this.lastRefillAt = now;
            this.lastAccessAt = now;
        }

        private synchronized RateLimitDecision tryConsume(RateLimitRule rule, Instant now) {
            this.lastRule = rule;
            this.lastAccessAt = now;
            refill(rule, now);

            if (tokens >= 1) {
                if (tokens == rule.capacity()) {
                    lastRefillAt = now;
                }
                tokens -= 1;
                return new RateLimitDecision(true, tokens, 0);
            }

            long nanosPerToken = rule.nanosPerToken();
            long elapsedNanos = Math.max(0L, Duration.between(lastRefillAt, now).toNanos());
            long remainingNanos = Math.max(1L, nanosPerToken - elapsedNanos);
            long retryAfterSeconds = Math.max(1L, (remainingNanos + 999_999_999L) / 1_000_000_000L);
            return new RateLimitDecision(false, 0, retryAfterSeconds);
        }

        private void refill(RateLimitRule rule, Instant now) {
            Duration elapsed = Duration.between(lastRefillAt, now);
            if (elapsed.isNegative() || elapsed.isZero()) {
                return;
            }
            if (!elapsed.minus(rule.refillPeriod()).isNegative()) {
                tokens = rule.capacity();
                lastRefillAt = now;
                return;
            }
            long nanosPerToken = rule.nanosPerToken();
            long refilled = elapsed.toNanos() / nanosPerToken;
            if (refilled > 0) {
                tokens = Math.min(rule.capacity(), tokens + refilled);
                lastRefillAt = tokens == rule.capacity()
                        ? now
                        : lastRefillAt.plusNanos(refilled * nanosPerToken);
            }
        }

        private synchronized boolean isIdleFull(Instant now) {
            if (lastRule == null) {
                return false;
            }
            refill(lastRule, now);
            return tokens >= lastRule.capacity()
                    && !Duration.between(lastAccessAt, now).minus(lastRule.refillPeriod()).isNegative();
        }

        private synchronized Instant lastAccessAt() {
            return lastAccessAt;
        }
    }
}
