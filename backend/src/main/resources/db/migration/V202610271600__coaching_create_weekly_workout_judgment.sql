-- Coaching 주간 운동 목표 판정(논리 ERD 5장, 모델 문서 2.3, REQ-COACH-16, S15P31E101-259).
-- 한 행은 한 회원·한 주의 판정이다. 진행 중인 주는 달성했을 때만, 미달성은 주 마감 때만 만든다. 만든 뒤 바꾸지 않으므로 updated_at을 두지 않는다(스키마 규칙 3장 이력 예외).
-- 유일 키가 같은 주를 한 번만 판정하게 한다. 즉시 판정과 주 마감이 겹치면 한쪽만 남는다.
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다. 유일 키가 member_id로 시작하므로 회원별 조회 인덱스를 따로 두지 않는다.

CREATE TABLE weekly_workout_judgment (
    id               BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT,
    member_id        BIGINT UNSIGNED  NOT NULL,
    week_start_date  DATE             NOT NULL,
    is_achieved      TINYINT(1)       NOT NULL,
    counted_count    INT              NOT NULL,
    target_count     INT              NOT NULL,
    judged_at        DATETIME(6)      NOT NULL,
    created_at       DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_weekly_workout_judgment_member_id_week_start_date (member_id, week_start_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
