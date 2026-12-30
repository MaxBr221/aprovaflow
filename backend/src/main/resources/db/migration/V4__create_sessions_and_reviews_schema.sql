CREATE TABLE study_sessions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    topic_id            UUID NOT NULL,
    user_id             UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    study_type          VARCHAR(20) NOT NULL,
    duration_seconds    INTEGER NOT NULL,
    questions_attempted INTEGER NOT NULL DEFAULT 0,
    questions_correct   INTEGER NOT NULL DEFAULT 0,
    started_at          TIMESTAMPTZ NOT NULL,
    finished_at         TIMESTAMPTZ NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_study_sessions_topic_user
        FOREIGN KEY (topic_id, user_id)
        REFERENCES topics (id, user_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_study_sessions_type
        CHECK (study_type IN ('THEORY', 'REVIEW', 'QUESTIONS', 'LAW')),
    CONSTRAINT ck_study_sessions_duration_positive
        CHECK (duration_seconds > 0),
    CONSTRAINT ck_study_sessions_questions_attempted
        CHECK (questions_attempted >= 0),
    CONSTRAINT ck_study_sessions_questions_correct
        CHECK (questions_correct >= 0 AND questions_correct <= questions_attempted),
    CONSTRAINT ck_study_sessions_finished_after_start
        CHECK (finished_at >= started_at)
);

CREATE INDEX idx_sessions_user_date
    ON study_sessions (user_id, finished_at DESC, id DESC);

CREATE INDEX idx_sessions_topic_date
    ON study_sessions (topic_id, finished_at DESC, id DESC);

CREATE TABLE review_schedules (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    topic_id         UUID NOT NULL,
    user_id          UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    accuracy_rate    NUMERIC(5, 2),
    status           VARCHAR(20) NOT NULL,
    last_studied_at  TIMESTAMPTZ NOT NULL,
    next_review_date DATE NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_review_schedules_topic UNIQUE (topic_id),
    CONSTRAINT fk_review_schedules_topic_user
        FOREIGN KEY (topic_id, user_id)
        REFERENCES topics (id, user_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_review_schedules_accuracy_range
        CHECK (accuracy_rate IS NULL OR (accuracy_rate >= 0 AND accuracy_rate <= 100)),
    CONSTRAINT ck_review_schedules_status
        CHECK (status IN ('CRITICAL', 'ATTENTION', 'MASTERED'))
);

CREATE INDEX idx_reviews_user_next_date
    ON review_schedules (user_id, next_review_date ASC, status);
