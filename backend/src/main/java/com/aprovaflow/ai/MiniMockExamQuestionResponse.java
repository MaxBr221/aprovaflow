package com.aprovaflow.ai;

import java.util.List;
import java.util.UUID;

public record MiniMockExamQuestionResponse(
        UUID topicId,
        String topicName,
        String subjectName,
        String statement,
        List<String> options,
        int correctOptionIndex,
        String explanation,
        String trapHighlight) {}
