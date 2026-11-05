-- 마지막 끼니 다시 추천 이력과 요청 상태를 더하고 기존 배치 시점 값은 유지한다(S15P31E101-513 D1).
ALTER TABLE last_meal_recommendation
    ADD COLUMN refresh_count INT NOT NULL DEFAULT 0,
    ADD COLUMN refresh_requested_at DATETIME(6) NULL,
    ADD COLUMN last_refresh_result VARCHAR(30) NULL;

CREATE TABLE last_meal_refresh_page (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    recommendation_id BIGINT UNSIGNED NOT NULL,
    refresh_no INT NOT NULL,
    target_kcal          DECIMAL(8,2)    NOT NULL,
    carb_percent         DECIMAL(8,2)    NOT NULL,
    protein_percent      DECIMAL(8,2)    NOT NULL,
    fat_percent          DECIMAL(8,2)    NOT NULL,
    intake_kcal          INT             NOT NULL,
    intake_carb_g        DECIMAL(8,2)    NOT NULL,
    intake_protein_g     DECIMAL(8,2)    NOT NULL,
    intake_fat_g         DECIMAL(8,2)    NOT NULL,
    food_id              BIGINT UNSIGNED NOT NULL,
    food_name            VARCHAR(255)    NOT NULL,
    grams                INT             NOT NULL,
    kcal_per_100g        DECIMAL(8,2)    NOT NULL,
    carb_per_100g        DECIMAL(8,2)    NOT NULL,
    protein_per_100g     DECIMAL(8,2)    NOT NULL,
    fat_per_100g         DECIMAL(8,2)    NOT NULL,
    reason               VARCHAR(200)    NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_last_meal_refresh_page_recommendation_id_refresh_no (recommendation_id, refresh_no),
    CONSTRAINT fk_last_meal_refresh_page_last_meal_recommendation
        FOREIGN KEY (recommendation_id) REFERENCES last_meal_recommendation (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
