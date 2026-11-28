ALTER TABLE shopkeeper_profiles
    ADD COLUMN address             VARCHAR(500),
    ADD COLUMN maps_url            VARCHAR(500),
    ADD COLUMN verification_status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (verification_status IN ('PENDING', 'VERIFIED', 'REJECTED')),
    ADD COLUMN rejection_reason    VARCHAR(500),
    ADD COLUMN verified_by         UUID REFERENCES users (id),
    ADD COLUMN verified_at         TIMESTAMPTZ,
    ADD COLUMN submitted_at        TIMESTAMPTZ;

CREATE INDEX idx_shop_status ON shopkeeper_profiles (verification_status, submitted_at);

CREATE TABLE shop_documents
(
    id              UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    shop_profile_id UUID         NOT NULL REFERENCES shopkeeper_profiles (id) ON DELETE CASCADE,
    doc_type        VARCHAR(30)  NOT NULL,
    storage_key     VARCHAR(255) NOT NULL,
    original_name   VARCHAR(255),
    content_type    VARCHAR(100) NOT NULL,
    size_bytes      BIGINT       NOT NULL,
    uploaded_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (shop_profile_id, doc_type)
);