-- Workout AI 루틴 추천 작업(S15P31E101-807). 한 행은 회원이 등록한 추천 받기 한 번이다. 워커가 집어 AI를 부르고 결과를 남긴다.
-- 같은 등록은 (member_id, client_request_id) 유일 키가 한 번만 받는다. 응답을 못 받은 앱이 같은 값으로 다시 보내면 같은 행을 찾는다.
-- 회원의 진행 중(PENDING·RUNNING) 작업은 하나다. 생성 열 active_member_id의 유일 키로 막는다. 끝난 행은 NULL이라 여러 개여도 걸리지 않는다.
-- 임대(lease_token, lease_until)는 워커가 행을 쥐고 있다는 표시다. 만료 판단과 새 만료 시각은 DB의 NOW(6)로 정해 호스트 시계 차이를 타지 않는다.
-- survey와 weight_kg는 워커가 실행하려고 잠시 둔다. 자유 입력에 건강 정보가 들어갈 수 있어 끝나면 NULL로 비운다. 끝난 행은 7일 뒤 지운다.
-- comment는 스키마 규칙 2장대로 TEXT다. AI 응답의 상한(200자)은 AI 쪽 스키마가 지킨다.
-- recommendation_id는 도메인 안 참조라 외래 키를 둔다(스키마 규칙 5장). 탈퇴 정리는 작업 행을 추천보다 먼저 지워야 한다.
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다.

CREATE TABLE ai_routine_recommendation_job (
    id                    BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT,
    member_id             BIGINT UNSIGNED  NOT NULL,
    client_request_id     CHAR(36)         NOT NULL,
    status                VARCHAR(30)      NOT NULL,
    survey                JSON             NULL,
    weight_kg             DECIMAL(8, 2)    NULL,
    attempts              INT              NOT NULL DEFAULT 0,
    lease_token           CHAR(36)         NULL,
    lease_until           DATETIME(6)      NULL,
    recommendation_id     BIGINT UNSIGNED  NULL,
    failure_code          VARCHAR(50)      NULL,
    comment               TEXT             NULL,
    active_member_id      BIGINT UNSIGNED  GENERATED ALWAYS AS (
                              IF(status IN ('PENDING', 'RUNNING'), member_id, NULL)) STORED,
    created_at            DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at            DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    finished_at           DATETIME(6)      NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_ai_routine_recommendation_job_member_id_client_request_id
        UNIQUE (member_id, client_request_id),
    CONSTRAINT uk_ai_routine_recommendation_job_active_member_id UNIQUE (active_member_id),
    -- 워커가 집는 조회: status = 'PENDING' 또는 (status = 'RUNNING' AND lease_until < NOW(6))
    KEY idx_ai_routine_recommendation_job_status_lease_until (status, lease_until),
    -- 7일 정리 조회: finished_at < 기준 시각
    KEY idx_ai_routine_recommendation_job_finished_at (finished_at),
    CONSTRAINT fk_ai_routine_recommendation_job_ai_routine_recommendation
        FOREIGN KEY (recommendation_id) REFERENCES ai_routine_recommendation (id),
    CONSTRAINT ck_ai_routine_recommendation_job_status
        CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED')),
    CONSTRAINT ck_ai_routine_recommendation_job_attempts CHECK (attempts >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
