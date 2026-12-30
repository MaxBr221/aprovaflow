package com.aprovaflow.study;

import java.time.LocalDate;

public record RecordedStudySessionResponse(
        StudySessionResponse session,
        ReviewScheduleSummary reviewSchedule,
        int currentStreakDays,
        LocalDate lastStudyDate,
        FatigueAlertResponse fatigueAlert) {}
