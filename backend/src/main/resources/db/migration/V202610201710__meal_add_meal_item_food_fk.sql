-- 식사 항목의 음식 ID가 음식 목록의 음식을 가리키게 한다(S15P31E101-77). 같은 Meal 도메인 안의 관계라 외래 키를 선언한다(스키마 규칙 5장).
-- 음식은 지우지 않고 제공을 멈추므로 이미 기록한 항목이 가리키는 행은 남는다. 음식 목록에 없는 음식은 food_id가 NULL이라 제약을 받지 않는다.
ALTER TABLE meal_item
    ADD CONSTRAINT fk_meal_item_food FOREIGN KEY (food_id) REFERENCES food (id);
