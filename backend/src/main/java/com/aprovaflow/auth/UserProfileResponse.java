package com.aprovaflow.auth;

import com.aprovaflow.user.AuthProvider;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        String name,
        String email,
        AuthProvider authProvider,
        boolean emailVerified,
        boolean isAdmin,
        PlanType planType,
        Instant proCourtesyExpiresAt,
        int weeklyGoalMinutes,
        int currentStreakDays,
        LocalDate lastStudyDate,
        List<DayOfWeek> restWeekdays,
        Instant createdAt) {

    public static UserProfileResponse from(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getAuthProvider(),
                user.isEmailVerified(),
                false,
                user.getPlanType(),
                user.getProCourtesyExpiresAt(),
                user.getWeeklyGoalMinutes(),
                user.getCurrentStreakDays(),
                user.getLastStudyDate(),
                user.getRestWeekdays(),
                user.getCreatedAt());
    }

    public static UserProfileResponse from(User user, Instant now, boolean isAdmin) {
        PlanType effectivePlan = user.effectivePlanType(now);
        Instant courtesyExpiresAt =
                effectivePlan == PlanType.PRO ? user.getProCourtesyExpiresAt() : null;
        return new UserProfileResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getAuthProvider(),
                user.isEmailVerified(),
                isAdmin,
                effectivePlan,
                courtesyExpiresAt,
                user.getWeeklyGoalMinutes(),
                user.getCurrentStreakDays(),
                user.getLastStudyDate(),
                user.getRestWeekdays(),
                user.getCreatedAt());
    }

    @Override
    public String toString() {
        return "UserProfileResponse{id=" + id
                + ", email='[REDACTED]'"
                + ", authProvider=" + authProvider
                + ", planType=" + planType
                + '}';
    }
}
