-- Meal 식사 기록과 음식 항목(S15P31E101-76). 모델: docs/design/models/meal.md
-- meal_item.food_id의 외래 키(fk_meal_item_food)는 food 테이블을 만드는 S15P31E101-77에서 더한다.

CREATE TABLE meal (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    client_uuid CHAR(36)        NOT NULL,
    member_id   BIGINT UNSIGNED NOT NULL,
    eaten_at    DATETIME(6)     NOT NULL,
    meal_type   VARCHAR(30)     NOT NULL,
    deleted_at  DATETIME(6)     NULL,
    version     BIGINT          NOT NULL,
    created_at  DATETIME(6)     NOT NULL,
    updated_at  DATETIME(6)     NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_meal_client_uuid UNIQUE (client_uuid),
    INDEX idx_meal_member_id_eaten_at (member_id, eaten_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 음식 항목은 식별자 없는 값 객체라 엔티티에 시각을 두지 않는다. created_at·updated_at은 DB가 채운다.
CREATE TABLE meal_item (
    meal_id                 BIGINT UNSIGNED NOT NULL,
    item_order              INT             NOT NULL,
    food_id                 BIGINT UNSIGNED NULL,
    food_name               VARCHAR(50)     NOT NULL,
    grams                   INT             NOT NULL,
    kcal_per_100g           DECIMAL(8, 2)   NULL,
    carbohydrate_g_per_100g DECIMAL(8, 2)   NULL,
    protein_g_per_100g      DECIMAL(8, 2)   NULL,
    fat_g_per_100g          DECIMAL(8, 2)   NULL,
    created_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (meal_id, item_order),
    CONSTRAINT fk_meal_item_meal FOREIGN KEY (meal_id) REFERENCES meal (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
