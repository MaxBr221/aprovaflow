package com.aprovaflow.study;

public record ReviewCountsResponse(
        int critical,
        int attention,
        int mastered,
        int dueToday) {}
