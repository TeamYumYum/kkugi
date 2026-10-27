-- Raw source weight is provenance, not an inferred portion or a verified serving.
-- Existing rows remain readable. New imported rows have no verified serving size.
ALTER TABLE food
    MODIFY serving_grams INT NULL,
    ADD COLUMN brand_name VARCHAR(100) NULL,
    ADD COLUMN catalog_source VARCHAR(30) NULL,
    ADD COLUMN source_metadata JSON NULL;
