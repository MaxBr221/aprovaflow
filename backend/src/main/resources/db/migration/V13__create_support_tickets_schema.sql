CREATE TABLE support_tickets (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID REFERENCES users (id) ON DELETE SET NULL,
    requester_name  VARCHAR(120) NOT NULL,
    requester_email VARCHAR(254) NOT NULL,
    category        VARCHAR(32) NOT NULL CHECK (category IN ('QUESTION', 'BUG', 'FEEDBACK', 'BILLING', 'OTHER')),
    subject         VARCHAR(160) NOT NULL,
    message         VARCHAR(3000) NOT NULL,
    page_url        VARCHAR(500),
    status          VARCHAR(24) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED')),
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,

    CONSTRAINT ck_support_tickets_name_not_blank
        CHECK (btrim(requester_name) <> ''),
    CONSTRAINT ck_support_tickets_email_not_blank
        CHECK (btrim(requester_email) <> ''),
    CONSTRAINT ck_support_tickets_subject_not_blank
        CHECK (btrim(subject) <> ''),
    CONSTRAINT ck_support_tickets_message_not_blank
        CHECK (btrim(message) <> '')
);

CREATE INDEX idx_support_tickets_user_created
    ON support_tickets (user_id, created_at DESC, id DESC)
    WHERE user_id IS NOT NULL;
