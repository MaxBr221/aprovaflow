ALTER TABLE topic_error_notes
    ALTER COLUMN summary TYPE VARCHAR(600);

ALTER TABLE topic_error_notes
    ADD COLUMN card_type VARCHAR(20) NOT NULL DEFAULT 'BASIC',
    ADD COLUMN answer VARCHAR(500),
    ADD COLUMN ease_factor NUMERIC(4, 2) NOT NULL DEFAULT 2.50,
    ADD COLUMN interval_days INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN repetitions INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN lapses INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_review_date DATE NOT NULL DEFAULT CURRENT_DATE,
    ADD COLUMN last_reviewed_at TIMESTAMPTZ;

ALTER TABLE topic_error_notes
    ADD CONSTRAINT ck_topic_error_notes_card_type CHECK (card_type IN ('BASIC', 'CLOZE')),
    ADD CONSTRAINT ck_topic_error_notes_ease_factor CHECK (ease_factor >= 1.30),
    ADD CONSTRAINT ck_topic_error_notes_interval CHECK (interval_days >= 0),
    ADD CONSTRAINT ck_topic_error_notes_repetitions CHECK (repetitions >= 0),
    ADD CONSTRAINT ck_topic_error_notes_lapses CHECK (lapses >= 0);

CREATE INDEX idx_topic_error_notes_anki_due
    ON topic_error_notes (user_id, is_resolved, next_review_date ASC, created_at DESC);
