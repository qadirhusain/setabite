ALTER TABLE influencer_profiles
    ADD COLUMN photo_key VARCHAR(100),
    ADD COLUMN photo_content_type VARCHAR(50),
    ADD COLUMN photo_updated_at   TIMESTAMPTZ;