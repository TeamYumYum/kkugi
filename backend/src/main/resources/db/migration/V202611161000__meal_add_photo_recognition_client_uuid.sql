-- 폰이 사진마다 만든 요청 식별 값으로 같은 사진의 다시 보내기를 가린다(S15P31E101-719, docs/design/models/meal.md 2.2).
-- 값 없이 보내는 이전 앱과 기존 행은 NULL이다. MySQL 유일 제약은 NULL을 여럿 허용한다.
-- NULL을 허용하므로 이 열을 모르는 이전 코드의 INSERT가 실패하지 않는다(스키마 규칙 7장).
ALTER TABLE meal_photo_recognition
    ADD COLUMN client_uuid CHAR(36) NULL AFTER photo_id,
    ADD CONSTRAINT uk_meal_photo_recognition_client_uuid UNIQUE (client_uuid);
