-- 운동 목록(docs/design/models/workout.md). 행은 R__workout_exercise_seed.sql이 넣는다(스키마 규칙 7장).
-- 운동은 지우지 않고 is_active로 제공을 멈춘다(REQ-WORKOUT-28).
-- 행을 넣는 경로가 Flyway뿐이라 이름·부위·장비 규칙(모델 1.1·1.2)을 CHECK로도 지킨다. 어기면 적용이 실패하고 기동이 멈춘다.
CREATE TABLE exercise (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    source_id  VARCHAR(10)     NOT NULL,
    name_ko    VARCHAR(100)    NOT NULL,
    name_en    VARCHAR(100)    NOT NULL,
    body_part  VARCHAR(30)     NOT NULL,
    equipment  VARCHAR(30)     NOT NULL,
    is_active  TINYINT(1)      NOT NULL,
    created_at DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_exercise_source_id UNIQUE (source_id),
    CONSTRAINT ck_exercise_name_not_blank CHECK (TRIM(name_ko) <> '' AND TRIM(name_en) <> ''),
    CONSTRAINT ck_exercise_body_part CHECK (body_part IN ('LOWER_BODY', 'BACK', 'CHEST', 'SHOULDER', 'ARM', 'CORE')),
    CONSTRAINT ck_exercise_equipment CHECK (equipment IN ('BARBELL', 'DUMBBELL', 'CABLE', 'MACHINE', 'SMITH_MACHINE', 'PLATE', 'BODYWEIGHT'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
