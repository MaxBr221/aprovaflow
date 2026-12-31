package com.aprovaflow.auth;

import com.aprovaflow.user.AuthProvider;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import java.time.Instant;
import java.util.UUID;

public record RegisteredUserResponse(
        UUID id,
        String name,
        String email,
        AuthProvider authProvider,
        boolean emailVerified,
        PlanType planType,
        int weeklyGoalMinutes,
        int currentStreakDays,
        Instant createdAt) {

    public static RegisteredUserResponse from(User user) {
        return new RegisteredUserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getAuthProvider(),
                user.isEmailVerified(),
                user.getPlanType(),
                user.getWeeklyGoalMinutes(),
                user.getCurrentStreakDays(),
                user.getCreatedAt());
    }

    @Override
    public String toString() {
        return "RegisteredUserResponse{id=" + id
                + ", email='[REDACTED]'"
                + ", authProvider=" + authProvider
                + ", planType=" + planType
                + '}';
    }
}
