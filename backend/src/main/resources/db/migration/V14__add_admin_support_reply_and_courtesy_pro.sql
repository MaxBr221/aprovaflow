ALTER TABLE users
    ADD COLUMN pro_courtesy_expires_at TIMESTAMPTZ;

ALTER TABLE support_tickets
    ADD COLUMN admin_reply VARCHAR(3000),
    ADD COLUMN replied_at TIMESTAMPTZ;
