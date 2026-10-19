-- Growth 성장 기록과 판정 기록(논리 ERD 6장, 모델 문서 docs/design/models/growth.md 2장).
-- 스트릭은 판정 기록 전체로 다시 센 값을 growth_record에 저장해 둔다. version은 동시 갱신 감지용 낙관적 락 컬럼이다.
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다. 판정 기록의 유일 키가 member_id로 시작하므로 회원별 조회 인덱스를 따로 두지 않는다.
-- 판정 기록은 만든 뒤 바뀌지 않으므로 updated_at을 두지 않는다. created_at이 반영한 시각이다.

CREATE TABLE growth_record (
    id                            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id                     BIGINT UNSIGNED NOT NULL,
    started_on                    DATE            NOT NULL,
    diet_streak_days              INT             NOT NULL DEFAULT 0,
    diet_longest_days             INT             NOT NULL DEFAULT 0,
    diet_last_judged_on           DATE            NULL,
    workout_streak_weeks          INT             NOT NULL DEFAULT 0,
    workout_longest_weeks         INT             NOT NULL DEFAULT 0,
    workout_last_week_start_date  DATE            NULL,
    version                       INT             NOT NULL DEFAULT 0,
    created_at                    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_growth_record_member_id (member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE growth_daily_judgment (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id    BIGINT UNSIGNED NOT NULL,
    goal_date    DATE            NOT NULL,
    is_achieved  BOOLEAN         NOT NULL,
    created_at   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_growth_daily_judgment_member_id_goal_date (member_id, goal_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE growth_weekly_judgment (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id        BIGINT UNSIGNED NOT NULL,
    week_start_date  DATE            NOT NULL,
    is_achieved      BOOLEAN         NOT NULL,
    created_at       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_growth_weekly_judgment_member_id_week_start_date (member_id, week_start_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
