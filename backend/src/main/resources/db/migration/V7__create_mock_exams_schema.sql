CREATE TABLE mock_exams (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id          UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    plan_id          UUID NOT NULL,
    title            VARCHAR(150) NOT NULL,
    taken_on         DATE NOT NULL,
    scoring_mode     VARCHAR(20) NOT NULL,
    wrong_penalty    NUMERIC(6, 4) NOT NULL,
    total_questions  INTEGER NOT NULL,
    correct_answers  INTEGER NOT NULL,
    wrong_answers    INTEGER NOT NULL,
    blank_answers    INTEGER NOT NULL,
    raw_score        NUMERIC(8, 2) NOT NULL,
    net_score        NUMERIC(8, 2) NOT NULL,
    net_percentage   NUMERIC(6, 2) NOT NULL,
    duration_minutes INTEGER,
    notes            VARCHAR(500),
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_mock_exams_plan_user
        FOREIGN KEY (plan_id, user_id)
        REFERENCES study_plans (id, user_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_mock_exams_title_not_blank CHECK (btrim(title) <> ''),
    CONSTRAINT ck_mock_exams_scoring_mode
        CHECK (scoring_mode IN ('CEBRASPE', 'MULTIPLE_CHOICE', 'CUSTOM')),
    CONSTRAINT ck_mock_exams_wrong_penalty_range
        CHECK (wrong_penalty >= 0 AND wrong_penalty <= 2),
    CONSTRAINT ck_mock_exams_counts_valid CHECK (
        total_questions > 0
        AND correct_answers >= 0
        AND wrong_answers >= 0
        AND blank_answers >= 0
        AND correct_answers + wrong_answers + blank_answers = total_questions
    ),
    CONSTRAINT ck_mock_exams_duration_positive
        CHECK (duration_minutes IS NULL OR duration_minutes > 0)
);

CREATE INDEX idx_mock_exams_user_plan_date
    ON mock_exams (user_id, plan_id, taken_on ASC, created_at ASC, id ASC);
