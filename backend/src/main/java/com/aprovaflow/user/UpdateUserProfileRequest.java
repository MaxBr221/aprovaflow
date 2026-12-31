package com.aprovaflow.user;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.util.List;

public record UpdateUserProfileRequest(
        @Size(max = User.MAX_NAME_LENGTH, message = "Nome deve ter no máximo 120 caracteres.")
        String name,

        @Min(value = User.MIN_WEEKLY_GOAL_MINUTES, message = "A meta semanal deve ser de pelo menos 1 minuto.")
        @Max(value = User.MAX_WEEKLY_GOAL_MINUTES, message = "A meta semanal não pode exceder 10080 minutos.")
        Integer weeklyGoalMinutes,

        @Size(max = User.MAX_REST_WEEKDAYS, message = "Escolha no máximo 2 dias de folga por semana.")
        List<DayOfWeek> restWeekdays) {

    public UpdateUserProfileRequest(String name, Integer weeklyGoalMinutes) {
        this(name, weeklyGoalMinutes, null);
    }

    @Override
    public String toString() {
        return "UpdateUserProfileRequest{name='[REDACTED]', weeklyGoalMinutes="
                + weeklyGoalMinutes
                + ", restWeekdays=" + restWeekdays
                + '}';
    }
}
