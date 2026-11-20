-- 유실되면 안 되는 도메인 이벤트의 발행 기록(S15P31E101-792, ADR-0035). 이벤트 하나를 듣는 핸들러마다 한 줄이다.
-- 발행한 쪽의 저장과 같은 트랜잭션에 쓰고, processed_at이 비어 있으면 릴레이가 다시 전달한다. next_attempt_at이 비어 있으면 멈춘 줄이다.
-- created_at은 앱이 발행 기록 시계(한국 시간)로 직접 넣는다. 처리 지연 지표와 릴레이의 시각 비교가 같은 시계를 쓰게 하기 위해서다.
CREATE TABLE event_publication (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    event_type      VARCHAR(255)    NOT NULL,
    handler_id      VARCHAR(100)    NOT NULL,
    payload         JSON            NOT NULL,
    attempts        INT             NOT NULL,
    next_attempt_at DATETIME(6)     NULL,
    processed_at    DATETIME(6)     NULL,
    created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX idx_event_publication_processed_at_next_attempt_at (processed_at, next_attempt_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
