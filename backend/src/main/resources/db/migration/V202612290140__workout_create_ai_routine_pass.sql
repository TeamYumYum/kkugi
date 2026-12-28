-- AI 루틴 추천 이용권(REQ-WORKOUT-01, ADR-0038). 주 5회를 다 쓴 회원이 추천을 더 받을 때 한 장씩 쓴다.
-- 잔액은 회원마다 한 줄이고 조건부 UPDATE로만 줄인다. CHECK가 음수를 막는다. member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다.
CREATE TABLE ai_routine_pass (
    member_id     BIGINT UNSIGNED NOT NULL,
    balance       INT             NOT NULL,
    created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (member_id),
    CONSTRAINT ck_ai_routine_pass_balance CHECK (balance >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 이용권 이력. 추가만 한다. GRANT의 source_id는 결제 주문 ID, USE와 RESTORE의 source_id는 추천 작업 ID다.
-- 유일 키가 같은 결제의 두 번 지급과 같은 작업의 두 번 차감·복원을 막는다. 작업은 7일 뒤 지워지므로 외래 키를 걸지 않는다.
CREATE TABLE ai_routine_pass_entry (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id     BIGINT UNSIGNED NOT NULL,
    entry_type    VARCHAR(30)     NOT NULL,
    source_id     BIGINT UNSIGNED NOT NULL,
    quantity      INT             NOT NULL,
    created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_ai_routine_pass_entry_entry_type_source_id UNIQUE (entry_type, source_id),
    INDEX idx_ai_routine_pass_entry_member_id (member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 이용권으로 받은 추천은 순번 6부터다. 무료 5회 상한은 애플리케이션이 지키고 같은 순번은 유일 키가 막는다.
ALTER TABLE ai_routine_recommendation
    DROP CHECK ck_ai_routine_recommendation_ordinal,
    ADD CONSTRAINT ck_ai_routine_recommendation_ordinal CHECK (ordinal >= 1);
