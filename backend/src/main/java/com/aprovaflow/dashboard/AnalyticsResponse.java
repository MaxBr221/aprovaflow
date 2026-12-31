package com.aprovaflow.dashboard;

import com.aprovaflow.study.FatigueThermometerResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record AnalyticsResponse(
        AnalyticsRange range,
        LocalDate startDate,
        LocalDate endDate,
        long totalDurationSeconds,
        BigDecimal totalHours,
        long totalQuestionsAttempted,
        long totalQuestionsCorrect,
        BigDecimal averageQuestionsPerHour,
        List<DailyStudyHoursResponse> dailyHours,
        List<EvolutionPointResponse> weeklyEvolution,
        List<EvolutionPointResponse> monthlyEvolution,
        List<SubjectAccuracyResponse> subjectAccuracy,
        List<SubjectStudyDistributionResponse> hoursBySubject,
        List<StudyTypeDistributionResponse> hoursByStudyType,
        List<DurationHistogramBinResponse> durationHistogram,
        FatigueThermometerResponse fatigueThermometer,
        List<TimelineBucketResponse> stackedTimeline,
        List<TopicStudyDistributionResponse> hoursByTopic) {}
