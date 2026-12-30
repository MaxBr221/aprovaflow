package com.aprovaflow.dashboard;

import java.util.UUID;

public record NextCycleTopicResponse(
        UUID topicId,
        String topicName,
        UUID subjectId,
        String subjectName,
        String subjectColorHex,
        String externalQuestionsUrl) {}
