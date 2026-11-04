-- 목표 칼로리 주간 재조정의 저장 기반(S15P31E101-497, REQ-COACH-14, docs/design/weekly-target-adjustment.md).
-- 확장 단계다(스키마 규칙 7장). 이미 있는 program 행의 두 열은 비워 둔다. 첫 주간 재조정이 calc_input으로 출발값을 만든다.

ALTER TABLE program
    ADD COLUMN estimate JSON NULL,
    ADD COLUMN basis    JSON NULL;

CREATE TABLE plan_adjustment (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id   BIGINT UNSIGNED NOT NULL,
    week_start_date DATE        NOT NULL,
    outcome     VARCHAR(30)     NOT NULL,
    reason      VARCHAR(40)     NULL,
    program_id  BIGINT UNSIGNED NULL,
    created_at  DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_plan_adjustment_member_id_week_start_date (member_id, week_start_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
