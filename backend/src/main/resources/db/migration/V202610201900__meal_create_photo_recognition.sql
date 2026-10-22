-- 사진 인식 애그리거트(S15P31E101-174, docs/design/models/meal.md 2.2 사진 인식). 사진, 인식 결과, 후보를 둔다.
-- 세 테이블 모두 만든 뒤 바뀌지 않고 지우지 않는다(REQ-NF-09, Q-MEAL-12). 그래서 updated_at을 두지 않는다(스키마 규칙 3장).
-- 사진 바이트는 업무 DB에 둔다(플랜 D1, 가정). 인식 결과를 읽을 때 바이트를 싣지 않도록 사진을 따로 둔다.
-- member_id는 도메인 밖 참조라 외래 키를 선언하지 않는다(스키마 규칙 5장).

-- 사진 하나. 상한 10MiB(10485760바이트)는 FastAPI 인식의 상한과 같고 MEDIUMBLOB(16MiB 미만)에 들어간다.
CREATE TABLE meal_photo (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    format     VARCHAR(30)     NOT NULL,
    size_bytes INT             NOT NULL,
    content    MEDIUMBLOB      NOT NULL,
    created_at DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT ck_meal_photo_size_bytes CHECK (size_bytes BETWEEN 1 AND 10485760)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 사진 인식 하나. 성공(RECOGNIZED)이면 모델이 있고 실패 이유가 없으며, 실패(FAILED)면 그 반대다. 생성 시각이 인식 시각이다.
CREATE TABLE meal_photo_recognition (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id      BIGINT UNSIGNED NOT NULL,
    photo_id       BIGINT UNSIGNED NOT NULL,
    status         VARCHAR(30)     NOT NULL,
    failure_reason VARCHAR(30)     NULL,
    model_name     VARCHAR(100)    NULL,
    model_version  VARCHAR(50)     NULL,
    model_stage    VARCHAR(50)     NULL,
    created_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_meal_photo_recognition_photo_id UNIQUE (photo_id),
    CONSTRAINT fk_meal_photo_recognition_meal_photo FOREIGN KEY (photo_id) REFERENCES meal_photo (id),
    CONSTRAINT ck_meal_photo_recognition_status CHECK (
        (status = 'RECOGNIZED' AND failure_reason IS NULL AND model_name IS NOT NULL AND model_version IS NOT NULL)
        OR (status = 'FAILED' AND failure_reason IS NOT NULL AND model_name IS NULL AND model_version IS NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 인식 후보. 모델이 알려 준 순위·분류 코드·신뢰도와, 음식 목록에서 이름이 같은 음식을 찾았을 때의 시점 값(음식 ID, 기준 중량, 100그램당 영양)을 둔다.
-- 목록에 없는 음식은 food_id가 NULL이고 양과 영양이 0이다. 순위 칸 이름은 MySQL 예약어 RANK를 피했다.
CREATE TABLE meal_photo_recognition_candidate (
    recognition_id          BIGINT UNSIGNED NOT NULL,
    candidate_rank          INT             NOT NULL,
    model_food_code         VARCHAR(30)     NOT NULL,
    confidence              DECIMAL(5, 4)   NOT NULL,
    food_id                 BIGINT UNSIGNED NULL,
    food_name               VARCHAR(50)     NOT NULL,
    grams                   INT             NOT NULL,
    kcal_per_100g           DECIMAL(8, 2)   NOT NULL,
    carbohydrate_g_per_100g DECIMAL(8, 2)   NOT NULL,
    protein_g_per_100g      DECIMAL(8, 2)   NOT NULL,
    fat_g_per_100g          DECIMAL(8, 2)   NOT NULL,
    created_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (recognition_id, candidate_rank),
    CONSTRAINT fk_meal_photo_recognition_candidate_meal_photo_recognition
        FOREIGN KEY (recognition_id) REFERENCES meal_photo_recognition (id),
    CONSTRAINT fk_meal_photo_recognition_candidate_food FOREIGN KEY (food_id) REFERENCES food (id),
    CONSTRAINT ck_meal_photo_recognition_candidate_rank CHECK (candidate_rank BETWEEN 1 AND 3),
    CONSTRAINT ck_meal_photo_recognition_candidate_confidence CHECK (confidence BETWEEN 0 AND 1),
    CONSTRAINT ck_meal_photo_recognition_candidate_grams CHECK (grams BETWEEN 0 AND 5000)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
