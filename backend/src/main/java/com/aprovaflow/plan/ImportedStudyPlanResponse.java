package com.aprovaflow.plan;

public record ImportedStudyPlanResponse(
        StudyPlanResponse plan,
        int subjectsCount,
        int topicsCount) {}
