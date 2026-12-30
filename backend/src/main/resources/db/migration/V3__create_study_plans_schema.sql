CREATE TABLE study_plans (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name        VARCHAR(150) NOT NULL,
    description VARCHAR(500),
    exam_date   DATE,
    is_active   BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_study_plans_id_user UNIQUE (id, user_id),
    CONSTRAINT ck_study_plans_name_not_blank CHECK (btrim(name) <> '')
);

CREATE UNIQUE INDEX uq_study_plans_active_per_user
    ON study_plans (user_id)
    WHERE is_active = TRUE;

CREATE INDEX idx_study_plans_user_created
    ON study_plans (user_id, created_at DESC, id DESC);

CREATE TABLE subjects (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    plan_id     UUID NOT NULL,
    user_id     UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name        VARCHAR(150) NOT NULL,
    color_hex   VARCHAR(7) NOT NULL,
    weight      INTEGER NOT NULL DEFAULT 1,
    cycle_order INTEGER NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_subjects_id_user UNIQUE (id, user_id),
    CONSTRAINT fk_subjects_plan_user
        FOREIGN KEY (plan_id, user_id)
        REFERENCES study_plans (id, user_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_subjects_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_subjects_color_hex CHECK (color_hex ~ '^#[0-9A-Fa-f]{6}$'),
    CONSTRAINT ck_subjects_weight_range CHECK (weight BETWEEN 1 AND 3),
    CONSTRAINT ck_subjects_cycle_order_non_negative CHECK (cycle_order >= 0)
);

CREATE INDEX idx_subjects_user_plan_order
    ON subjects (user_id, plan_id, cycle_order ASC, id ASC);

CREATE INDEX idx_subjects_plan_order
    ON subjects (plan_id, cycle_order ASC, id ASC);

CREATE TABLE topics (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    subject_id             UUID NOT NULL,
    user_id                UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name                   VARCHAR(300) NOT NULL,
    external_questions_url VARCHAR(1000),
    is_completed           BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order             INTEGER NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ NOT NULL,
    updated_at             TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_topics_id_user UNIQUE (id, user_id),
    CONSTRAINT fk_topics_subject_user
        FOREIGN KEY (subject_id, user_id)
        REFERENCES subjects (id, user_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_topics_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_topics_external_url_http
        CHECK (external_questions_url IS NULL OR external_questions_url ~ '^https?://.+'),
    CONSTRAINT ck_topics_sort_order_non_negative CHECK (sort_order >= 0)
);

CREATE INDEX idx_topics_user_subject_order
    ON topics (user_id, subject_id, sort_order ASC, id ASC);

CREATE INDEX idx_topics_subject_order
    ON topics (subject_id, sort_order ASC, id ASC);
