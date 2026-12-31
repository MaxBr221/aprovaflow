package com.aprovaflow.dashboard;

import java.math.BigDecimal;
import java.util.UUID;

public record TimelineSubjectSegmentResponse(
        UUID subjectId,
        String subjectName,
        String subjectColorHex,
        int totalMinutes,
        BigDecimal hours) {}
