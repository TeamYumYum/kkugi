-- 식단 마일스톤 정의와 최초 획득 사실. 원천 판정과 함께 application 트랜잭션에서 지급한다.
CREATE TABLE badge (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    code           VARCHAR(30)     NOT NULL,
    name           VARCHAR(50)     NOT NULL,
    description    VARCHAR(255)    NOT NULL,
    category       VARCHAR(30)     NOT NULL,
    condition_kind VARCHAR(30)     NOT NULL,
    threshold      INT             NOT NULL,
    created_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_badge_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE member_badge (
    id                   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id            BIGINT UNSIGNED NOT NULL,
    badge_id             BIGINT UNSIGNED NOT NULL,
    earned_at            DATETIME(6)     NOT NULL,
    evidence_streak_days INT             NOT NULL,
    created_at           DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_badge_member_id_badge_id (member_id, badge_id),
    CONSTRAINT fk_member_badge_badge FOREIGN KEY (badge_id) REFERENCES badge (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
