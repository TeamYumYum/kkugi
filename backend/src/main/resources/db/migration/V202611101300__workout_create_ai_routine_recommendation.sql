-- Workout AI 루틴 추천 결과(REQ-WORKOUT-01, D54, S15P31E101-573).
-- 한 행은 회원이 받은 추천 하나다. 설문과 AI 설명 문장은 저장하지 않는다. 자유 입력의 수술·통증 내용이 되풀이될 수 있기 때문이다.
-- 행 수가 그 주(한국 시간 월요일 시작)의 사용 횟수다. 유일 키와 CHECK가 회원·주마다 순번 1-5만 허용해 동시 요청에도 5회를 넘지 않는다.
-- 만든 뒤 바꾸지 않으므로 updated_at이 없다. 탈퇴 때만 지운다.
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다. 유일 키가 (member_id, week_start_date)로 시작하므로 조회 인덱스를 따로 두지 않는다.

CREATE TABLE ai_routine_recommendation (
    id                    BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT,
    member_id             BIGINT UNSIGNED  NOT NULL,
    week_start_date       DATE             NOT NULL,
    ordinal               INT              NOT NULL,
    routines              JSON             NOT NULL,
    is_medical_notice     TINYINT(1)       NOT NULL,
    created_at            DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_ai_routine_recommendation_member_id_week_start_date_ordinal
        UNIQUE (member_id, week_start_date, ordinal),
    CONSTRAINT ck_ai_routine_recommendation_ordinal CHECK (ordinal BETWEEN 1 AND 5)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
