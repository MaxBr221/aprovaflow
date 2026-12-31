package com.aprovaflow.study;

import java.util.List;

public record TopicErrorNotesOverviewResponse(
        List<TopicErrorNoteResponse> items,
        long totalCount,
        long pendingCount,
        Integer maxNotes,
        boolean canCreateMore,
        long dueCount) {}
