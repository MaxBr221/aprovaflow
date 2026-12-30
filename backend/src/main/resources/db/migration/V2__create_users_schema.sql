CREATE TABLE users (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name                VARCHAR(120) NOT NULL,
    email               VARCHAR(254) NOT NULL,
    password_hash       VARCHAR(255),
    auth_provider       VARCHAR(20) NOT NULL,
    plan_type           VARCHAR(20) NOT NULL DEFAULT 'FREE',
    weekly_goal_minutes INTEGER NOT NULL DEFAULT 600,
    current_streak_days INTEGER NOT NULL DEFAULT 0,
    last_study_date     DATE,
    created_at          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,

    CONSTRAINT ck_users_name_not_blank
        CHECK (btrim(name) <> ''),
    CONSTRAINT ck_users_email_not_blank
        CHECK (btrim(email) <> ''),
    CONSTRAINT ck_users_auth_provider
        CHECK (auth_provider IN ('LOCAL', 'GOOGLE')),
    CONSTRAINT ck_users_plan_type
        CHECK (plan_type IN ('FREE', 'PRO')),
    CONSTRAINT ck_users_weekly_goal_positive
        CHECK (weekly_goal_minutes > 0),
    CONSTRAINT ck_users_streak_non_negative
        CHECK (current_streak_days >= 0),
    CONSTRAINT ck_users_local_requires_password_hash
        CHECK (
            (auth_provider = 'LOCAL' AND password_hash IS NOT NULL AND btrim(password_hash) <> '')
            OR (auth_provider = 'GOOGLE')
        )
);

CREATE UNIQUE INDEX uq_users_email_lower ON users (LOWER(email));
