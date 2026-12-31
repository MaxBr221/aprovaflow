ALTER TABLE users
    ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE users
   SET email_verified = TRUE
 WHERE auth_provider = 'GOOGLE';

CREATE TABLE auth_action_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    action_type VARCHAR(32) NOT NULL CHECK (action_type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET')),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_auth_action_tokens_expires_after_created CHECK (expires_at > created_at)
);

CREATE INDEX idx_auth_action_tokens_user_type_active
    ON auth_action_tokens (user_id, action_type)
    WHERE consumed_at IS NULL AND revoked_at IS NULL;

CREATE INDEX idx_auth_action_tokens_expires_at
    ON auth_action_tokens (expires_at);
