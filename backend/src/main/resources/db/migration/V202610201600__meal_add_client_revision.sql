-- 식사 저장 순번(S15P31E101-151). 같은 client_uuid로 온 저장 가운데 마지막으로 적용한 순번이다. 모델: docs/design/models/meal.md 1.1
-- 기본값 1은 이 열을 모르는 이전 코드로 되돌려도 INSERT가 실패하지 않게 하고, 기존 행을 첫 저장으로 본다(스키마 규칙 7장 하위 호환).
ALTER TABLE meal
    ADD COLUMN client_revision INT NOT NULL DEFAULT 1 AFTER client_uuid;
