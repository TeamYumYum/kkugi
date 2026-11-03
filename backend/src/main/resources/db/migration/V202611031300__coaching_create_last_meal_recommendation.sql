-- 마지막 끼니 추천의 판단 근거와 음식 시점 값을 같은 행에 둔다(REQ-COACH-08, S15P31E101-474).
-- 회원·날짜당 하나다. 회원과 음식은 다른 도메인이므로 외래 키를 두지 않는다.
-- 추천 항목 열은 RECOMMENDED일 때만 채운다. 재시도 조회는 상태·예약 시각 인덱스를 쓴다.
CREATE TABLE last_meal_recommendation (
    id                   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id            BIGINT UNSIGNED NOT NULL,
    recommendation_date  DATE            NOT NULL,
    status               VARCHAR(30)     NOT NULL,
    target_kcal          DECIMAL(8,2)    NOT NULL,
    carb_percent         DECIMAL(8,2)    NOT NULL,
    protein_percent      DECIMAL(8,2)    NOT NULL,
    fat_percent          DECIMAL(8,2)    NOT NULL,
    intake_kcal          INT             NOT NULL,
    intake_carb_g        DECIMAL(8,2)    NOT NULL,
    intake_protein_g     DECIMAL(8,2)    NOT NULL,
    intake_fat_g         DECIMAL(8,2)    NOT NULL,
    food_id              BIGINT UNSIGNED NULL,
    food_name            VARCHAR(255)    NULL,
    grams                INT             NULL,
    kcal_per_100g        DECIMAL(8,2)    NULL,
    carb_per_100g        DECIMAL(8,2)    NULL,
    protein_per_100g     DECIMAL(8,2)    NULL,
    fat_per_100g         DECIMAL(8,2)    NULL,
    reason               VARCHAR(200)    NULL,
    attempt_count        INT             NOT NULL,
    next_attempt_at      DATETIME(6)     NULL,
    notified_at          DATETIME(6)     NULL,
    created_at           DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at           DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_last_meal_recommendation_member_id_recommendation_date (member_id, recommendation_date),
    KEY idx_last_meal_recommendation_status_next_attempt_at (status, next_attempt_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
