CREATE TABLE ai_usage_logs (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    operation     VARCHAR(40) NOT NULL,
    action        VARCHAR(60) NOT NULL,
    usage_month   VARCHAR(7)  NOT NULL,
    plan_type     VARCHAR(20) NOT NULL,
    model_name    VARCHAR(80) NOT NULL,
    status        VARCHAR(20) NOT NULL,
    input_tokens  INTEGER,
    output_tokens INTEGER,
    total_tokens  INTEGER,
    error_summary VARCHAR(240),
    created_at    TIMESTAMPTZ NOT NULL,
    finished_at   TIMESTAMPTZ,

    CONSTRAINT ck_ai_usage_logs_operation
        CHECK (operation IN ('EDITAL_EXTRACTION', 'ANALYSIS')),
    CONSTRAINT ck_ai_usage_logs_action_not_blank
        CHECK (btrim(action) <> ''),
    CONSTRAINT ck_ai_usage_logs_usage_month_utc
        CHECK (usage_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    CONSTRAINT ck_ai_usage_logs_plan_type
        CHECK (plan_type IN ('FREE', 'PRO')),
    CONSTRAINT ck_ai_usage_logs_model_not_blank
        CHECK (btrim(model_name) <> ''),
    CONSTRAINT ck_ai_usage_logs_status
        CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED')),
    CONSTRAINT ck_ai_usage_logs_input_tokens_non_negative
        CHECK (input_tokens IS NULL OR input_tokens >= 0),
    CONSTRAINT ck_ai_usage_logs_output_tokens_non_negative
        CHECK (output_tokens IS NULL OR output_tokens >= 0),
    CONSTRAINT ck_ai_usage_logs_total_tokens_non_negative
        CHECK (total_tokens IS NULL OR total_tokens >= 0),
    CONSTRAINT ck_ai_usage_logs_finished_after_created
        CHECK (finished_at IS NULL OR finished_at >= created_at),
    CONSTRAINT ck_ai_usage_logs_status_lifecycle CHECK (
        (status = 'PENDING' AND finished_at IS NULL AND error_summary IS NULL)
        OR (status = 'COMPLETED' AND finished_at IS NOT NULL AND error_summary IS NULL)
        OR (status = 'FAILED' AND finished_at IS NOT NULL)
    )
);

CREATE INDEX idx_ai_usage_logs_user_month_op_status
    ON ai_usage_logs (user_id, usage_month, operation, status, created_at);
