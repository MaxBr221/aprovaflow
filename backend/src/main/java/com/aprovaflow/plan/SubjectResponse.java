package com.aprovaflow.plan;

import java.time.Instant;
import java.util.UUID;

public record SubjectResponse(
        UUID id,
        UUID planId,
        String name,
        String colorHex,
        int weight,
        int cycleOrder,
        Instant createdAt,
        Instant updatedAt) {

    public static SubjectResponse from(Subject subject) {
        return new SubjectResponse(
                subject.getId(),
                subject.getPlanId(),
                subject.getName(),
                subject.getColorHex(),
                subject.getWeight(),
                subject.getCycleOrder(),
                subject.getCreatedAt(),
                subject.getUpdatedAt());
    }
}
