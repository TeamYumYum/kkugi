-- Coaching 체중 기록(논리 ERD 5장, 모델 문서 2.2, Q-COACH-15). 회원·날짜당 하나이고 같은 날 다시 기록하면 행을 갱신한다.
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다. 유일 키가 member_id로 시작하므로 회원별 조회 인덱스를 따로 두지 않는다.

CREATE TABLE weight_record (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id    BIGINT UNSIGNED NOT NULL,
    recorded_on  DATE            NOT NULL,
    weight_kg    DECIMAL(8, 2)   NOT NULL,
    source       VARCHAR(30)     NOT NULL,
    created_at   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_weight_record_member_id_recorded_on (member_id, recorded_on)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
