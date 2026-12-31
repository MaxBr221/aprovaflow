package com.aprovaflow.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

final class AiTestFixtures {

    private AiTestFixtures() {}

    static AiProperties defaultProperties(boolean enabled, String apiKey) {
        return defaultPropertiesWithFallback(enabled, apiKey, "");
    }

    static AiProperties defaultPropertiesWithFallback(
            boolean enabled, String apiKey, String fallbackModel) {
        return new AiProperties(
                enabled,
                apiKey,
                "https://generativelanguage.googleapis.com",
                "2026-05-20",
                "gemini-3.5-flash-lite",
                "gemini-3.8-flash",
                fallbackModel,
                Duration.ofSeconds(30),
                Duration.ofMinutes(2),
                1,
                3,
                20,
                60);
    }

    static final class MutableTestClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableTestClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void setInstant(Instant next) {
            current.set(next);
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
            return current.get();
        }
    }
}
