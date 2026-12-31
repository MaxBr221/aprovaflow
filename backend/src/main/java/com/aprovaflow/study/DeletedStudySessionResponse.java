package com.aprovaflow.study;

import java.time.LocalDate;
import java.util.UUID;

public record DeletedStudySessionResponse(
        UUID deletedSessionId,
        int currentStreakDays,
        LocalDate lastStudyDate) {}
