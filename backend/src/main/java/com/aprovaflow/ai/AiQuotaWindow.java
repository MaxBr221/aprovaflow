package com.aprovaflow.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;

record AiQuotaWindow(
        Instant now,
        String usageMonth,
        Instant resetsAt,
        Instant pendingCutoff) {

    static AiQuotaWindow current(Clock clock, Duration pendingReservationTtl) {
        Instant now = clock.instant();
        YearMonth month = YearMonth.from(now.atZone(ZoneOffset.UTC));
        Instant resetsAt = month.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        return new AiQuotaWindow(
                now,
                month.toString(),
                resetsAt,
                now.minus(pendingReservationTtl));
    }
}
