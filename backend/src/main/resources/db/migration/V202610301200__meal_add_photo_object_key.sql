-- 식사 사진 바이트를 S3 비공개 경로로 옮긴다(S15P31E101-387). 새 사진은 객체 키만 두고 바이트는 DB에 두지 않는다.
-- 이 마이그레이션 전에 저장된 사진은 content에 바이트가 있고 키가 없다. S15P31E101-390이 그 사진을 S3로 옮긴 뒤 content를 지운다.
-- 그때까지 한 행에는 키나 바이트 중 하나가 반드시 있다.
ALTER TABLE meal_photo
    ADD COLUMN object_key VARCHAR(200) NULL AFTER size_bytes,
    MODIFY COLUMN content MEDIUMBLOB NULL,
    ADD CONSTRAINT uk_meal_photo_object_key UNIQUE (object_key),
    ADD CONSTRAINT ck_meal_photo_stored CHECK (object_key IS NOT NULL OR content IS NOT NULL);
