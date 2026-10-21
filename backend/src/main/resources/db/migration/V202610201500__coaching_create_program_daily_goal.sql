-- Coaching 코칭 계획과 하루 목표(논리 ERD 5장, 모델 문서 2.2, REQ-COACH-01·03).
-- program 행 하나가 계획 버전 하나다. 회원당 열린 버전(ended_on이 빈 행)은 하나이고, 생성 열 open_member_id의 유일 키로 막는다.
-- 닫힌 버전은 open_member_id가 NULL이라 여러 개여도 유일 키에 걸리지 않는다.
-- 재계산 대기(recalc_requested_at)는 REQ-COACH-17 작업에서, 달성 판정 열은 S15P31E101-167에서 더한다.
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다.

CREATE TABLE program (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id       BIGINT UNSIGNED NOT NULL,
    target_kcal     DECIMAL(7, 1)   NOT NULL,
    carb_ratio      DECIMAL(4, 1)   NOT NULL,
    protein_ratio   DECIMAL(4, 1)   NOT NULL,
    fat_ratio       DECIMAL(4, 1)   NOT NULL,
    calc_input      JSON            NOT NULL,
    source          VARCHAR(30)     NOT NULL,
    started_on      DATE            NOT NULL,
    ended_on        DATE            NULL,
    open_member_id  BIGINT UNSIGNED GENERATED ALWAYS AS (IF(ended_on IS NULL, member_id, NULL)) STORED,
    created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_program_open_member_id (open_member_id),
    KEY idx_program_member_id (member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE daily_goal (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id    BIGINT UNSIGNED NOT NULL,
    goal_date    DATE            NOT NULL,
    target_kcal  DECIMAL(7, 1)   NOT NULL,
    created_at   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_daily_goal_member_id_goal_date (member_id, goal_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
