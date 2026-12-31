package com.aprovaflow.ai;

public record AiGenerationResult(
        String text,
        Integer inputTokens,
        Integer outputTokens,
        Integer totalTokens) {}
