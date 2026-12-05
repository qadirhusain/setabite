-- V8: security hardening
--  1) email verification (OTP)
--  2) password_changed_at: password reset ke baad purane JWT turant invalid
--  3) revoked_tokens: logout kiye hue token restart ke baad bhi revoked rahein (Redis ke bina bhi)
--  4) manual payment confirm ka reference/amount/note (audit)
--  5) purani city values ki spacing normalize (same-city matching ke liye)

ALTER TABLE users
    ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN password_changed_at TIMESTAMPTZ;

-- Jo users pehle se hain (admin, Google, purane signup) unka login na tute: verified maane jaate hain
UPDATE users
SET email_verified = TRUE;

CREATE TABLE email_otps
(
    id         UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code_hash  VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    attempts   INTEGER     NOT NULL DEFAULT 0,
    used       BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_email_otps_user ON email_otps (user_id, created_at DESC);
CREATE INDEX idx_email_otps_expiry ON email_otps (expires_at);

CREATE TABLE revoked_tokens
(
    jti        VARCHAR(64) PRIMARY KEY,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_revoked_tokens_expiry ON revoked_tokens (expires_at);

-- Unverified accounts ki safai (cleanup job) aur login par lookup
CREATE INDEX idx_users_unverified ON users (created_at) WHERE email_verified = FALSE;

ALTER TABLE plan_orders
    ADD COLUMN manual_reference VARCHAR(100),
    ADD COLUMN manual_note         VARCHAR(500),
    ADD COLUMN manual_amount_paise BIGINT;

UPDATE shopkeeper_profiles
SET city = regexp_replace(btrim(city), '\s+', ' ', 'g');
UPDATE influencer_profiles
SET city = regexp_replace(btrim(city), '\s+', ' ', 'g');
