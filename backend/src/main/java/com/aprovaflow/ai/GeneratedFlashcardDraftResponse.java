package com.aprovaflow.ai;

import com.aprovaflow.study.FlashcardType;

public record GeneratedFlashcardDraftResponse(
        String summary,
        String answer,
        String details,
        FlashcardType cardType) {}
