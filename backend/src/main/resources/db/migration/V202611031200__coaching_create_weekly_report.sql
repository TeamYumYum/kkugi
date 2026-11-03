-- Coaching 주간 리포트(논리 ERD 5장 weekly_report, 모델 문서 2.2 주간 리포트, REQ-COACH-09, S15P31E101-460).
-- 한 행은 한 회원·한 주의 리포트다. content는 만든 뒤 바꾸지 않는다. 도착 알림을 보내면 notified_at을 한 번 적으므로 updated_at을 둔다(스키마 규칙 2장).
-- 유일 키가 같은 주를 한 번만 만들게 한다. 정기 실행과 서버 시작 실행이 겹치면 한쪽만 남는다.
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다. 유일 키가 member_id로 시작하므로 회원별 조회 인덱스를 따로 두지 않는다.
-- 알림 작업은 week_start_date로 지난주 행을 찾는다. 회원 수가 적어 지금은 인덱스를 따로 두지 않는다.

CREATE TABLE weekly_report (
    id                 BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT,
    member_id          BIGINT UNSIGNED  NOT NULL,
    week_start_date    DATE             NOT NULL,
    period_start_date  DATE             NOT NULL,
    content            JSON             NOT NULL,
    notified_at        DATETIME(6)      NULL,
    created_at         DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_weekly_report_member_id_week_start_date (member_id, week_start_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
