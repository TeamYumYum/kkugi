-- 사진 식사가 사진 인식을 가리키게 한다(S15P31E101-175, docs/design/models/meal.md 1.1·2.2).
-- 사진 인식은 바뀌지 않으므로 연결은 식사 쪽에만 둔다. 사진 인식 하나로는 식사를 하나만 만든다(유일 제약, NULL은 여럿 허용).
-- photo_candidate_count는 연결한 사진 인식의 후보 수 시점 값이다. 사진 인식을 다시 읽지 않고 항목의 후보 순번을 확인한다.
-- 두 열 모두 기본값이 있거나 NULL을 허용해 이 열을 모르는 이전 코드로 되돌려도 INSERT가 실패하지 않는다(스키마 규칙 7장).
ALTER TABLE meal
    ADD COLUMN photo_recognition_id  BIGINT UNSIGNED NULL AFTER meal_type,
    ADD COLUMN photo_candidate_count INT             NOT NULL DEFAULT 0 AFTER photo_recognition_id,
    ADD CONSTRAINT uk_meal_photo_recognition_id UNIQUE (photo_recognition_id),
    ADD CONSTRAINT fk_meal_meal_photo_recognition FOREIGN KEY (photo_recognition_id) REFERENCES meal_photo_recognition (id),
    ADD CONSTRAINT ck_meal_photo_candidate_count CHECK (
        photo_candidate_count BETWEEN 0 AND 3
        AND (photo_recognition_id IS NOT NULL OR photo_candidate_count = 0));

-- 항목이 온 인식 후보의 순번. 후보에서 오지 않은 항목은 NULL이다.
-- 한 식사 안의 순번 중복은 DB 유일 제약으로 막지 않는다. 항목 목록을 순서 열로 바꿔 쓸 때 행 단위 갱신이 순간적으로 제약을 어길 수 있어 모델이 막는다.
ALTER TABLE meal_item
    ADD COLUMN candidate_rank INT NULL AFTER fat_g_per_100g,
    ADD CONSTRAINT ck_meal_item_candidate_rank CHECK (candidate_rank BETWEEN 1 AND 3);
