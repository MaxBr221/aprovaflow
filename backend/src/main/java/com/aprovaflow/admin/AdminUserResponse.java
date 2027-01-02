package com.aprovaflow.admin;

import com.aprovaflow.user.AuthProvider;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import java.time.Instant;
import java.util.UUID;

public record AdminUserResponse(
        UUID id,
        String name,
        String email,
        AuthProvider authProvider,
        boolean emailVerified,
        PlanType planType,
        boolean hasActivePaidSubscription,
        Instant proCourtesyExpiresAt,
        int currentStreakDays,
        Instant createdAt) {

    public static AdminUserResponse from(
            User user, Instant now, boolean hasActivePaidSubscription) {
        PlanType effectivePlan = user.effectivePlanType(now);
        Instant courtesyExpiresAt =
                effectivePlan == PlanType.PRO ? user.getProCourtesyExpiresAt() : null;
        return new AdminUserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getAuthProvider(),
                user.isEmailVerified(),
                effectivePlan,
                hasActivePaidSubscription,
                courtesyExpiresAt,
                user.getCurrentStreakDays(),
                user.getCreatedAt());
    }
}
