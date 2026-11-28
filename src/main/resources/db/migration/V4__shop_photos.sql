CREATE TABLE shop_photos
(
    id              UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    shop_profile_id UUID         NOT NULL REFERENCES shopkeeper_profiles (id) ON DELETE CASCADE,
    storage_key     VARCHAR(255) NOT NULL,
    original_name   VARCHAR(255),
    content_type    VARCHAR(100) NOT NULL,
    size_bytes      BIGINT       NOT NULL,
    is_board_photo  BOOLEAN      NOT NULL DEFAULT FALSE,
    uploaded_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_shop_photos_shop ON shop_photos (shop_profile_id);

-- Database level par bhi guarantee: ek shop ki sirf ek board photo
CREATE UNIQUE INDEX uq_shop_one_board_photo ON shop_photos (shop_profile_id) WHERE is_board_photo;