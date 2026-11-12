-- 회원 개인 음식(S15P31E101-656, docs/design/models/meal.md 2.2 음식). 확장만 한다.
-- owner_member_id가 NULL이면 공용 음식, 값이 있으면 그 회원만 보는 개인 음식이다. meal.member_id처럼 회원 FK는 두지 않는다.
-- 개인 음식의 원본 ID는 'MEMBER:' + 폰이 만든 UUID(43자)라 30자로는 담을 수 없어 50자로 넓힌다.
ALTER TABLE food
    MODIFY source_id VARCHAR(50) NOT NULL,
    ADD COLUMN owner_member_id BIGINT UNSIGNED NULL,
    ADD INDEX idx_food_owner_member_id (owner_member_id);
