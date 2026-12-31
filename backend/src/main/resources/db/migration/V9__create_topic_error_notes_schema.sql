CREATE TABLE topic_error_notes (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    topic_id     UUID NOT NULL,
    user_id      UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    summary      VARCHAR(200) NOT NULL,
    details      VARCHAR(2000),
    question_url VARCHAR(1000),
    is_resolved  BOOLEAN NOT NULL DEFAULT FALSE,
    resolved_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_topic_error_notes_topic_user
        FOREIGN KEY (topic_id, user_id)
        REFERENCES topics (id, user_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_topic_error_notes_summary_not_blank
        CHECK (btrim(summary) <> ''),
    CONSTRAINT ck_topic_error_notes_url_http
        CHECK (question_url IS NULL OR question_url ~ '^https?://.+')
);

CREATE INDEX idx_topic_error_notes_user_topic_created
    ON topic_error_notes (user_id, topic_id, is_resolved ASC, created_at DESC, id DESC);

CREATE INDEX idx_topic_error_notes_user_created
    ON topic_error_notes (user_id, is_resolved ASC, created_at DESC, id DESC);
