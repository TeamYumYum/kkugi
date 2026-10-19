-- Member 첫 테이블(논리 ERD 2장, 스키마 규칙 1~5장). 식별자는 BIGINT UNSIGNED AUTO_INCREMENT로 진행한다(S15P31E101-30 플랜 U5).
-- 도메인 안 참조(social_account -> member)는 외래 키를 선언한다. member_profile·member_device는 뒤 스토리에서 만든다.

CREATE TABLE member (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    nickname        VARCHAR(50)     NULL,
    status          VARCHAR(30)     NOT NULL,
    role            VARCHAR(30)     NOT NULL,
    onboarded_at    DATETIME(6)     NULL,
    deactivated_at  DATETIME(6)     NULL,
    created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE social_account (
    id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id         BIGINT UNSIGNED NOT NULL,
    provider          VARCHAR(30)     NOT NULL,
    provider_user_id  VARCHAR(255)    NOT NULL,
    email             VARCHAR(255)    NULL,
    created_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_social_account_provider_provider_user_id (provider, provider_user_id),
    KEY idx_social_account_member_id (member_id),
    CONSTRAINT fk_social_account_member FOREIGN KEY (member_id) REFERENCES member (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
