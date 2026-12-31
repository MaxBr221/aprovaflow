package com.aprovaflow.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RateLimitServiceTest {

    @Test
    void consumesCapacityReportsExactRetryAfterAndRefillsUpToCapUsingClock() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-30T12:00:00Z"));
        InMemoryTokenBucketRateLimitService service = new InMemoryTokenBucketRateLimitService(clock, 100);
        RateLimitRule rule = new RateLimitRule(3, Duration.ofSeconds(30)); // 1 token a cada 10s

        RateLimitDecision first = service.tryConsume("auth-login", "ip:198.51.100.1", rule);
        RateLimitDecision second = service.tryConsume("auth-login", "ip:198.51.100.1", rule);
        RateLimitDecision third = service.tryConsume("auth-login", "ip:198.51.100.1", rule);

        assertThat(first).isEqualTo(new RateLimitDecision(true, 2, 0));
        assertThat(second).isEqualTo(new RateLimitDecision(true, 1, 0));
        assertThat(third).isEqualTo(new RateLimitDecision(true, 0, 0));

        RateLimitDecision blockedAtZero = service.tryConsume("auth-login", "ip:198.51.100.1", rule);
        assertThat(blockedAtZero).isEqualTo(new RateLimitDecision(false, 0, 10));

        clock.advance(Duration.ofSeconds(5));
        RateLimitDecision blockedAtFive = service.tryConsume("auth-login", "ip:198.51.100.1", rule);
        assertThat(blockedAtFive).isEqualTo(new RateLimitDecision(false, 0, 5));

        clock.advance(Duration.ofSeconds(5));
        RateLimitDecision refilledOne = service.tryConsume("auth-login", "ip:198.51.100.1", rule);
        assertThat(refilledOne).isEqualTo(new RateLimitDecision(true, 0, 0));

        // Após longo período ocioso, balde enche no máximo até capacity (= 3)
        clock.advance(Duration.ofMinutes(5));
        assertThat(service.tryConsume("auth-login", "ip:198.51.100.1", rule).remainingTokens()).isEqualTo(2);
        assertThat(service.tryConsume("auth-login", "ip:198.51.100.1", rule).remainingTokens()).isEqualTo(1);
        assertThat(service.tryConsume("auth-login", "ip:198.51.100.1", rule).remainingTokens()).isEqualTo(0);
        assertThat(service.tryConsume("auth-login", "ip:198.51.100.1", rule).allowed()).isFalse();
    }

    @Test
    void isolatesBucketsAndKeysAndEnforcesBoundedMemoryEviction() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-30T12:00:00Z"));
        InMemoryTokenBucketRateLimitService service = new InMemoryTokenBucketRateLimitService(clock, 3);
        RateLimitRule rule = new RateLimitRule(1, Duration.ofMinutes(1));

        assertThat(service.tryConsume("auth-login", "ip:1", rule).allowed()).isTrue();
        assertThat(service.tryConsume("auth-login", "ip:1", rule).allowed()).isFalse();

        // Chave diferente e bucket diferente não são afetados
        assertThat(service.tryConsume("auth-register", "ip:1", rule).allowed()).isTrue();
        assertThat(service.tryConsume("auth-login", "ip:2", rule).allowed()).isTrue();

        assertThat(service.trackedBucketCount()).isEqualTo(3);

        // Chave adicional força evicção mantendo limite máximo de memória
        clock.advance(Duration.ofSeconds(1));
        assertThat(service.tryConsume("auth-login", "ip:3", rule).allowed()).isTrue();
        assertThat(service.trackedBucketCount()).isLessThanOrEqualTo(3);
    }

    @Test
    void rejectsInvalidRulesOrArguments() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-30T12:00:00Z"));
        InMemoryTokenBucketRateLimitService service = new InMemoryTokenBucketRateLimitService(clock, 100);

        assertThatThrownBy(() -> new InMemoryTokenBucketRateLimitService(clock, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RateLimitRule(0, Duration.ofMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RateLimitRule(5, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.tryConsume(" ", "ip:1", new RateLimitRule(1, Duration.ofMinutes(1))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant initial) {
            this.instant = initial;
        }

        void advance(Duration delta) {
            this.instant = this.instant.plus(delta);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
