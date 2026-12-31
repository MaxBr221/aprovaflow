package com.aprovaflow.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record TimelineBucketResponse(
        String key,
        String label,
        LocalDate startDate,
        LocalDate endDate,
        int totalMinutes,
        BigDecimal totalHours,
        List<TimelineSubjectSegmentResponse> segments) {}
