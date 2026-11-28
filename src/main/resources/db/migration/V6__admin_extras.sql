ALTER TABLE users
    ADD COLUMN disabled_at     TIMESTAMPTZ,
    ADD COLUMN disabled_by     UUID REFERENCES users (id),
    ADD COLUMN disabled_reason VARCHAR(500);

CREATE INDEX idx_users_role ON users (role);