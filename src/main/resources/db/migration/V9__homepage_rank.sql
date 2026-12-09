-- Homepage ranking: score nightly/hourly job se calculate hota hai (0-100)
ALTER TABLE influencer_profiles ADD COLUMN rank_score DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE shopkeeper_profiles ADD COLUMN rank_score DOUBLE PRECISION NOT NULL DEFAULT 0;

CREATE INDEX idx_inf_home ON influencer_profiles (verification_status, rank_score DESC);
CREATE INDEX idx_shop_home ON shopkeeper_profiles (verification_status, rank_score DESC);
