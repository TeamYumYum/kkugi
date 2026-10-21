-- 음식 목록(S15P31E101-77, docs/design/models/meal.md 2장 음식). 운영 데이터 적재는 보류한다.
-- 음식은 지우지 않고 is_active로 제공을 멈춘다. 식사 항목이 음식 ID로 가리키는 행이 남아야 하기 때문이다.
-- 추후 기준 데이터를 적재할 때도 이름·영양·기준 중량 규칙을 지키도록 CHECK를 둔다.
-- 이름 유일성은 제약으로 두지 않는다. 같은 이름의 여러 출처를 별도 행으로 보관할 수 있다.
CREATE TABLE food (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    source_id               VARCHAR(30)     NOT NULL,
    name                    VARCHAR(50)     NOT NULL,
    kcal_per_100g           DECIMAL(8, 2)   NOT NULL,
    carbohydrate_g_per_100g DECIMAL(8, 2)   NOT NULL,
    protein_g_per_100g      DECIMAL(8, 2)   NOT NULL,
    fat_g_per_100g          DECIMAL(8, 2)   NOT NULL,
    serving_grams           INT             NOT NULL,
    is_active               TINYINT(1)      NOT NULL,
    created_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_food_source_id UNIQUE (source_id),
    CONSTRAINT ck_food_name_not_blank CHECK (TRIM(name) <> ''),
    CONSTRAINT ck_food_nutrition_not_negative CHECK (
        kcal_per_100g >= 0 AND carbohydrate_g_per_100g >= 0 AND protein_g_per_100g >= 0 AND fat_g_per_100g >= 0),
    CONSTRAINT ck_food_serving_grams CHECK (serving_grams BETWEEN 1 AND 5000)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
