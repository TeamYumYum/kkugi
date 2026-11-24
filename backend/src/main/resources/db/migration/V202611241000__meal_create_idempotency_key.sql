-- 식사 수정·삭제 요청의 멱등 키(docs/design/models/meal.md 7장). 같은 회원·키의 재시도는 처음 성공 응답을 다시 주고 내용을 다시 쓰지 않는다.
-- 응답 본문은 나중에 다른 요청이 식사를 바꿔도, 처음 성공했을 때의 값을 그대로 돌려주기 위해 보관한다.
-- expires_at이 지난 줄은 정해진 시각 작업이 지운다. 앱이 만든 시각(한국 시간)을 쓴다.
CREATE TABLE meal_idempotency_key (
    id                    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id             BIGINT          NOT NULL,
    idempotency_key       VARCHAR(255)    NOT NULL,
    request_fingerprint   CHAR(64)        NOT NULL,
    status                VARCHAR(16)     NOT NULL,
    response_body         JSON            NULL,
    created_at            DATETIME(6)     NOT NULL,
    expires_at            DATETIME(6)     NOT NULL,
    updated_at            DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_meal_idempotency_member_key (member_id, idempotency_key),
    INDEX idx_meal_idempotency_expires_at (expires_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
