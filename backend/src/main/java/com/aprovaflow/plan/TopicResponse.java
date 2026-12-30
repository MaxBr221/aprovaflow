package com.aprovaflow.plan;

import java.time.Instant;
import java.util.UUID;

public record TopicResponse(
        UUID id,
        UUID subjectId,
        String name,
        String externalQuestionsUrl,
        boolean completed,
        int sortOrder,
        Instant createdAt,
        Instant updatedAt) {

    public static TopicResponse from(Topic topic) {
        return new TopicResponse(
                topic.getId(),
                topic.getSubjectId(),
                topic.getName(),
                topic.getExternalQuestionsUrl(),
                topic.isCompleted(),
                topic.getSortOrder(),
                topic.getCreatedAt(),
                topic.getUpdatedAt());
    }
}
