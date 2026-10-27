-- Coaching 주간 운동 목표(논리 ERD 5장, 모델 문서 2.2, REQ-COACH-16, S15P31E101-258).
-- 한 행은 "이 주부터 이 목표"다. 목표를 바꿀 때만 행이 생기고, 어떤 주의 목표는 그 주 이하의 가장 늦은 행이다.
-- 처음 정하면 이번 주 행(target_count 1, is_first_week TRUE)과 다음 주 행이 함께 생긴다. 다음 주가 오기 전에 다시 바꾸면 그 행을 고치므로 updated_at을 둔다.
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다. 유일 키가 member_id로 시작하므로 회원별 조회 인덱스를 따로 두지 않는다.

CREATE TABLE weekly_workout_goal (
    id                         BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT,
    member_id                  BIGINT UNSIGNED  NOT NULL,
    effective_week_start_date  DATE             NOT NULL,
    target_count               INT              NOT NULL,
    is_first_week              TINYINT(1)       NOT NULL,
    created_at                 DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                 DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_weekly_workout_goal_member_id_effective_week_start_date (member_id, effective_week_start_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
