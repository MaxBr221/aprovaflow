package com.aprovaflow.study;

public enum FlashcardRating {
    AGAIN(0),
    HARD(3),
    GOOD(4),
    EASY(5),
    DONE(5);

    private final int quality;

    FlashcardRating(int quality) {
        this.quality = quality;
    }

    public int quality() {
        return quality;
    }
}
