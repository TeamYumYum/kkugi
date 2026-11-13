-- 사진 인식 후보를 영역(region)에 묶는다(S15P31E101-660, docs/design/models/meal.md 1.1·2.2).
-- 후보는 한 영역의 대안 1~3개다. 1단계는 사진 전체가 영역 1이고 상자가 없다. 탐지 상자(S15P31E101-661)는 같은 열에 영역 여러 개와 상자를 채운다.
-- 상자는 영역의 값이지만 영역 테이블을 따로 두지 않고 그 영역의 후보 행마다 같은 값으로 둔다. 같은지는 모델이 확인한다.
-- 새 열은 기본값이 있거나 NULL을 허용해 이 열을 모르는 이전 코드의 INSERT가 실패하지 않는다(스키마 규칙 7장).
ALTER TABLE meal_photo_recognition_candidate
    ADD COLUMN region_no  INT           NOT NULL DEFAULT 1 AFTER recognition_id,
    ADD COLUMN box_x      DECIMAL(5, 4) NULL AFTER region_no,
    ADD COLUMN box_y      DECIMAL(5, 4) NULL AFTER box_x,
    ADD COLUMN box_width  DECIMAL(5, 4) NULL AFTER box_y,
    ADD COLUMN box_height DECIMAL(5, 4) NULL AFTER box_width,
    DROP PRIMARY KEY,
    ADD PRIMARY KEY (recognition_id, region_no, candidate_rank),
    ADD CONSTRAINT ck_meal_photo_recognition_candidate_region_no CHECK (region_no >= 1),
    ADD CONSTRAINT ck_meal_photo_recognition_candidate_box CHECK (
        (box_x IS NULL AND box_y IS NULL AND box_width IS NULL AND box_height IS NULL)
        OR (box_x IS NOT NULL AND box_y IS NOT NULL AND box_width IS NOT NULL AND box_height IS NOT NULL
            AND box_x BETWEEN 0 AND 1 AND box_y BETWEEN 0 AND 1
            AND box_width > 0 AND box_height > 0
            AND box_x + box_width <= 1 AND box_y + box_height <= 1));

-- 항목이 온 후보의 영역 번호. 후보 순번과 함께 있거나 함께 없다. 기존 행은 다음 마이그레이션이 채우므로 두 열의 짝은 지금 DB 제약으로 두지 않고 모델이 막는다.
ALTER TABLE meal_item
    ADD COLUMN candidate_region_no INT NULL AFTER fat_g_per_100g,
    ADD CONSTRAINT ck_meal_item_candidate_region_no CHECK (candidate_region_no >= 1);
