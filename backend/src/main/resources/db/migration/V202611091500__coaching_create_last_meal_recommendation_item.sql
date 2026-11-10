-- 기존 단일 음식 열을 유지하고 조합 항목과 표시 값을 확장한다(S15P31E101-583).
ALTER TABLE last_meal_recommendation
    ADD COLUMN light_dinner BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN insufficient BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN short_carb_g DECIMAL(8,2) NULL,
    ADD COLUMN short_protein_g DECIMAL(8,2) NULL,
    ADD COLUMN short_fat_g DECIMAL(8,2) NULL;
ALTER TABLE last_meal_refresh_page
    ADD COLUMN light_dinner BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN insufficient BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN short_carb_g DECIMAL(8,2) NULL,
    ADD COLUMN short_protein_g DECIMAL(8,2) NULL,
    ADD COLUMN short_fat_g DECIMAL(8,2) NULL;
CREATE TABLE last_meal_recommendation_item (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    recommendation_id BIGINT UNSIGNED NOT NULL,
    refresh_no INT NOT NULL,
    seq INT NOT NULL,
    food_id BIGINT UNSIGNED NOT NULL,
    food_name VARCHAR(255) NOT NULL,
    grams INT NOT NULL,
    `count` INT NULL,
    kcal_per_100g DECIMAL(8,2) NOT NULL,
    carb_per_100g DECIMAL(8,2) NOT NULL,
    protein_per_100g DECIMAL(8,2) NOT NULL,
    fat_per_100g DECIMAL(8,2) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_last_meal_item_recommendation_refresh_seq (recommendation_id, refresh_no, seq),
    CONSTRAINT fk_last_meal_recommendation_item_last_meal_recommendation
        FOREIGN KEY (recommendation_id) REFERENCES last_meal_recommendation (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
