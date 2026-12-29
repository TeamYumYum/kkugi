-- 결제 주문, 원장, 대사 불일치(ADR-0038).
-- 주문번호와 결제사 키는 대소문자를 구분하는 값이라 utf8mb4_bin으로 비교한다. 금액은 원 단위 정수다. 시각은 모두 앱의 한국 시간 시계 값이다. member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다.

-- 주문. 상태는 조건부 UPDATE로만 바뀐다. payment_key는 승인을 부르기 전에 저장해 응답을 잃어도 결제사에 물을 수 있게 한다.
-- 인덱스 (status, next_check_at)은 복구 작업이 확인할 때가 된 주문을 찾는 데 쓴다.
CREATE TABLE payment_order (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_no                VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    member_id               BIGINT UNSIGNED NOT NULL,
    client_request_id       CHAR(36)        NOT NULL,
    product_code            VARCHAR(30)     NOT NULL,
    quantity                INT             NOT NULL,
    amount                  BIGINT          NOT NULL,
    status                  VARCHAR(30)     NOT NULL,
    payment_key             VARCHAR(200) COLLATE utf8mb4_bin NULL,
    confirm_requested_at    DATETIME(6)     NULL,
    next_check_at           DATETIME(6)     NULL,
    check_count             INT             NOT NULL DEFAULT 0,
    failure_code            VARCHAR(100)    NULL,
    approved_at             DATETIME(6)     NULL,
    created_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_payment_order_order_no UNIQUE (order_no),
    CONSTRAINT uk_payment_order_payment_key UNIQUE (payment_key),
    CONSTRAINT uk_payment_order_member_id_client_request_id UNIQUE (member_id, client_request_id),
    CONSTRAINT ck_payment_order_amount CHECK (amount > 0),
    INDEX idx_payment_order_status_next_check_at (status, next_check_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 원장. 받은 돈 한 건이 한 줄이고 추가만 한다. 주문과 거래 키의 유일 키가 같은 결제를 두 번 적는 것을 막는다.
CREATE TABLE payment_ledger_entry (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    payment_order_id    BIGINT UNSIGNED NOT NULL,
    order_no            VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    payment_key         VARCHAR(200) COLLATE utf8mb4_bin NOT NULL,
    transaction_key     VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    amount              BIGINT          NOT NULL,
    approved_at         DATETIME(6)     NOT NULL,
    created_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_payment_ledger_entry_payment_order_id UNIQUE (payment_order_id),
    CONSTRAINT uk_payment_ledger_entry_transaction_key UNIQUE (transaction_key),
    CONSTRAINT fk_payment_ledger_entry_payment_order
        FOREIGN KEY (payment_order_id) REFERENCES payment_order (id),
    INDEX idx_payment_ledger_entry_approved_at (approved_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 대사 불일치. 결제사에만 있는 거래도 적으므로 주문에 외래 키를 걸지 않는다. resolved_at이 NULL이면 사람이 봐야 한다.
CREATE TABLE payment_reconciliation_issue (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    issue_type          VARCHAR(30)     NOT NULL,
    transaction_key     VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    order_no            VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    provider_amount     BIGINT          NULL,
    ledger_amount       BIGINT          NULL,
    detected_at         DATETIME(6)     NOT NULL,
    resolved_at         DATETIME(6)     NULL,
    created_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_payment_reconciliation_issue_issue_type_transaction_key UNIQUE (issue_type, transaction_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
