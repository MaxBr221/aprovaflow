package com.aprovaflow.plan;

public record MergeStudyPlansResponse(
        StudyPlanResponse plan,
        int sourcePlansCount,
        int mergedSubjectsCount,
        int mergedTopicsCount,
        int deduplicatedSubjectsCount,
        int deduplicatedTopicsCount) {}
