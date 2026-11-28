CREATE TABLE plans
(
    id                UUID PRIMARY KEY        DEFAULT gen_random_uuid(),
    name              VARCHAR(100)   NOT NULL,
    description       VARCHAR(1000),
    price             NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    influencer_videos INTEGER        NOT NULL CHECK (influencer_videos >= 0),
    active            BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT now()
);

CREATE TABLE plan_orders
(
    id                UUID PRIMARY KEY        DEFAULT gen_random_uuid(),
    shop_profile_id   UUID           NOT NULL REFERENCES shopkeeper_profiles (id),
    plan_id           UUID           NOT NULL REFERENCES plans (id),
    plan_name         VARCHAR(100)   NOT NULL,
    plan_price        NUMERIC(10, 2) NOT NULL,
    influencer_videos INTEGER        NOT NULL,
    status            VARCHAR(20)    NOT NULL DEFAULT 'PENDING_PAYMENT'
        CHECK (status IN ('PENDING_PAYMENT', 'ACTIVE', 'CANCELLED')),
    paid_at           TIMESTAMPTZ,
    confirmed_by      UUID REFERENCES users (id),
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT now()
);

CREATE INDEX idx_orders_shop ON plan_orders (shop_profile_id);
CREATE INDEX idx_orders_status ON plan_orders (status);

CREATE TABLE hire_requests
(
    id                    UUID PRIMARY KEY        DEFAULT gen_random_uuid(),
    order_id              UUID           NOT NULL REFERENCES plan_orders (id) ON DELETE CASCADE,
    influencer_profile_id UUID           NOT NULL REFERENCES influencer_profiles (id),
    video_count           INTEGER        NOT NULL CHECK (video_count BETWEEN 1 AND 10),
    same_city             BOOLEAN        NOT NULL,
    fee_per_video         NUMERIC(10, 2),
    extra_fee             NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (extra_fee >= 0),
    status                VARCHAR(20)    NOT NULL DEFAULT 'REQUESTED'
        CHECK (status IN ('REQUESTED', 'ACCEPTED', 'REJECTED', 'CANCELLED')),
    decision_reason       VARCHAR(500),
    created_at            TIMESTAMPTZ    NOT NULL DEFAULT now(),
    decided_at            TIMESTAMPTZ
);

CREATE INDEX idx_hire_order ON hire_requests (order_id);
CREATE INDEX idx_hire_influencer ON hire_requests (influencer_profile_id, status);

-- Ek order mein ek influencer ki sirf ek active request
CREATE UNIQUE INDEX uq_hire_active ON hire_requests (order_id, influencer_profile_id) WHERE status IN ('REQUESTED', 'ACCEPTED');

INSERT INTO plans (name, description, price, influencer_videos)
VALUES ('Starter 25K',
        'Website + 5 influencer-marketing videos + 5 normally edited videos + 1 month Meta ads + banners',
        25000.00, 5);