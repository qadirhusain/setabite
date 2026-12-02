-- ======================================================================
-- V7: Razorpay payments (plan orders + hire extra fee), refunds, webhook inbox
-- ======================================================================

-- ---------- plan_orders ----------
ALTER TABLE plan_orders DROP CONSTRAINT IF EXISTS plan_orders_status_check;
ALTER TABLE plan_orders
    ADD CONSTRAINT plan_orders_status_check
        CHECK (status IN ('PENDING_PAYMENT', 'ACTIVE', 'CANCELLED', 'EXPIRED', 'REFUNDED'));

ALTER TABLE plan_orders
    ADD COLUMN amount_paise BIGINT,
    ADD COLUMN razorpay_order_id  VARCHAR(64),
    ADD COLUMN payment_method     VARCHAR(10),
    ADD COLUMN expires_at         TIMESTAMPTZ,
    ADD COLUMN paid_payment_id    UUID,
    ADD COLUMN last_reconciled_at TIMESTAMPTZ;

UPDATE plan_orders
SET amount_paise = (plan_price * 100)::BIGINT;

-- Ab tak jo orders admin ne manually confirm kiye
UPDATE plan_orders
SET payment_method = 'MANUAL'
WHERE status = 'ACTIVE';

-- Purane pending orders ko expiry de do
UPDATE plan_orders
SET expires_at = now() + INTERVAL '24 hours'
WHERE status = 'PENDING_PAYMENT';

-- Ek shop + plan ke liye ek se zyada pending ho to sirf sabse naya rakho
UPDATE plan_orders
SET status = 'CANCELLED'
WHERE id IN (SELECT id
             FROM (SELECT id,
                          row_number() OVER (PARTITION BY shop_profile_id, plan_id ORDER BY created_at DESC) AS rn
                   FROM plan_orders
                   WHERE status = 'PENDING_PAYMENT') t
             WHERE t.rn > 1);

ALTER TABLE plan_orders
    ALTER COLUMN amount_paise SET NOT NULL,
    ADD CONSTRAINT chk_orders_amount CHECK (amount_paise >= 0),
    ADD CONSTRAINT chk_orders_payment_method CHECK (payment_method IN ('RAZORPAY', 'MANUAL', 'FREE'));

CREATE UNIQUE INDEX uq_orders_razorpay_order ON plan_orders (razorpay_order_id) WHERE razorpay_order_id IS NOT NULL;
CREATE UNIQUE INDEX uq_orders_one_pending ON plan_orders (shop_profile_id, plan_id) WHERE status = 'PENDING_PAYMENT';
CREATE INDEX idx_orders_expiry ON plan_orders (expires_at) WHERE status = 'PENDING_PAYMENT';

-- ---------- hire_requests (extra fee) ----------
ALTER TABLE hire_requests
    ADD COLUMN extra_fee_paise BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN extra_fee_status     VARCHAR(10) NOT NULL DEFAULT 'NONE',
    ADD COLUMN razorpay_order_id    VARCHAR(64),
    ADD COLUMN extra_fee_payment_id UUID,
    ADD COLUMN extra_fee_paid_at    TIMESTAMPTZ,
    ADD COLUMN last_reconciled_at   TIMESTAMPTZ;

UPDATE hire_requests
SET extra_fee_paise = (extra_fee * 100)::BIGINT;

-- Jo requests accept ho chuki hain aur extra fee baaki hai
UPDATE hire_requests
SET extra_fee_status = 'UNPAID'
WHERE extra_fee > 0
  AND status = 'ACCEPTED';

ALTER TABLE hire_requests
    ADD CONSTRAINT chk_hire_extra_paise CHECK (extra_fee_paise >= 0),
    ADD CONSTRAINT chk_hire_extra_status CHECK (extra_fee_status IN ('NONE', 'UNPAID', 'PAID', 'REFUNDED'));

CREATE UNIQUE INDEX uq_hire_razorpay_order ON hire_requests (razorpay_order_id) WHERE razorpay_order_id IS NOT NULL;

-- ---------- payments ----------
CREATE TABLE payments
(
    id                    UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    purpose               VARCHAR(10) NOT NULL CHECK (purpose IN ('PLAN', 'EXTRA_FEE')),
    order_id              UUID        NOT NULL REFERENCES plan_orders (id),
    hire_id               UUID REFERENCES hire_requests (id),
    razorpay_payment_id   VARCHAR(64) NOT NULL UNIQUE,
    razorpay_order_id     VARCHAR(64),
    amount_paise          BIGINT      NOT NULL CHECK (amount_paise >= 0),
    currency              VARCHAR(3)  NOT NULL DEFAULT 'INR',
    method                VARCHAR(30),
    status                VARCHAR(20) NOT NULL
        CHECK (status IN ('FAILED', 'AUTHORIZED', 'CAPTURED', 'PARTIALLY_REFUNDED', 'REFUNDED')),
    amount_refunded_paise BIGINT      NOT NULL DEFAULT 0 CHECK (amount_refunded_paise >= 0),
    disposition           VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (disposition IN ('PENDING', 'APPLIED', 'DUPLICATE', 'LATE', 'AMOUNT_MISMATCH')),
    error_code            VARCHAR(100),
    error_description     VARCHAR(500),
    capture_pending       BOOLEAN     NOT NULL DEFAULT FALSE,
    action_attempts       INTEGER     NOT NULL DEFAULT 0,
    next_action_at        TIMESTAMPTZ,
    last_error            VARCHAR(500),
    dispute_status        VARCHAR(40),
    captured_at           TIMESTAMPTZ,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_payments_order ON payments (order_id);
CREATE INDEX idx_payments_hire ON payments (hire_id) WHERE hire_id IS NOT NULL;
CREATE INDEX idx_payments_status ON payments (status);
CREATE INDEX idx_payments_attention ON payments (created_at DESC) WHERE disposition <> 'APPLIED';
CREATE INDEX idx_payments_capture ON payments (next_action_at) WHERE capture_pending;

ALTER TABLE plan_orders
    ADD CONSTRAINT fk_orders_paid_payment FOREIGN KEY (paid_payment_id) REFERENCES payments (id);
ALTER TABLE hire_requests
    ADD CONSTRAINT fk_hire_extra_payment FOREIGN KEY (extra_fee_payment_id) REFERENCES payments (id);

-- ---------- refunds ----------
CREATE TABLE payment_refunds
(
    id                 UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    payment_id         UUID        NOT NULL REFERENCES payments (id),
    razorpay_refund_id VARCHAR(64) UNIQUE,
    amount_paise       BIGINT      NOT NULL CHECK (amount_paise > 0),
    reason             VARCHAR(25) NOT NULL
        CHECK (reason IN ('ADMIN', 'AUTO_DUPLICATE', 'AUTO_LATE', 'AUTO_ORDER_REFUNDED')),
    note               VARCHAR(500),
    status             VARCHAR(10) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'CREATED', 'PROCESSED', 'FAILED', 'GAVE_UP')),
    requested_by       UUID REFERENCES users (id),
    attempts           INTEGER     NOT NULL DEFAULT 0,
    next_attempt_at    TIMESTAMPTZ,
    last_error         VARCHAR(500),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_refunds_payment ON payment_refunds (payment_id);
CREATE INDEX idx_refunds_due ON payment_refunds (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX idx_refunds_status ON payment_refunds (status);

-- ---------- webhook inbox ----------
CREATE TABLE payment_webhook_events
(
    id              UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    event_id        VARCHAR(128) NOT NULL UNIQUE,
    event_type      VARCHAR(80)  NOT NULL,
    payload         TEXT         NOT NULL,
    status          VARCHAR(12)  NOT NULL DEFAULT 'RECEIVED'
        CHECK (status IN ('RECEIVED', 'PROCESSING', 'PROCESSED', 'IGNORED', 'FAILED', 'DEAD')),
    attempts        INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ,
    locked_at       TIMESTAMPTZ,
    last_error      VARCHAR(500),
    received_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    processed_at    TIMESTAMPTZ
);

CREATE INDEX idx_webhook_retry ON payment_webhook_events (next_attempt_at) WHERE status IN ('RECEIVED', 'FAILED');
CREATE INDEX idx_webhook_status ON payment_webhook_events (status, received_at DESC);
