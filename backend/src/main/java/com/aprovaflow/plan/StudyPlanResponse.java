package com.aprovaflow.plan;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record StudyPlanResponse(
        UUID id,
        String name,
        String description,
        LocalDate examDate,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static StudyPlanResponse from(StudyPlan plan) {
        return new StudyPlanResponse(
                plan.getId(),
                plan.getName(),
                plan.getDescription(),
                plan.getExamDate(),
                plan.isActive(),
                plan.getCreatedAt(),
                plan.getUpdatedAt());
    }
}
