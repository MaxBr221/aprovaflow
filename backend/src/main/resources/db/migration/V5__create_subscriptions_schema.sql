CREATE TABLE subscriptions (
    id                           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                      UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    gateway                      VARCHAR(20) NOT NULL,
    external_customer_id         VARCHAR(120),
    external_subscription_id     VARCHAR(120),
    external_checkout_session_id VARCHAR(120),
    status                       VARCHAR(30) NOT NULL,
    current_period_end           TIMESTAMPTZ,
    created_at                   TIMESTAMPTZ NOT NULL,
    updated_at                   TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_subscriptions_user UNIQUE (user_id),
    CONSTRAINT ck_subscriptions_gateway
        CHECK (gateway IN ('STRIPE')),
    CONSTRAINT ck_subscriptions_status
        CHECK (status IN ('PENDING', 'ACTIVE', 'PAST_DUE', 'CANCELED', 'UNPAID'))
);

CREATE UNIQUE INDEX uq_subscriptions_external_sub_id
    ON subscriptions (external_subscription_id)
    WHERE external_subscription_id IS NOT NULL;

CREATE TABLE billing_webhook_events (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    gateway      VARCHAR(20) NOT NULL,
    event_id     VARCHAR(120) NOT NULL,
    event_type   VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_billing_webhook_event_id UNIQUE (gateway, event_id),
    CONSTRAINT ck_billing_webhook_gateway
        CHECK (gateway IN ('STRIPE'))
);
