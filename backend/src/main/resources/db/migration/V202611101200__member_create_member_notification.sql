-- 회원에게 보낸 알림을 알림함에서 다시 볼 수 있도록 남긴다(S15P31E101-603). 같은 알림 키는 한 행이고 다시 보내면 덮어쓴다.
CREATE TABLE member_notification (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id BIGINT UNSIGNED NOT NULL,
    notification_key VARCHAR(100) NOT NULL,
    type VARCHAR(30) NOT NULL,
    title VARCHAR(100) NOT NULL,
    body VARCHAR(500) NOT NULL,
    data JSON NOT NULL,
    sent_at DATETIME(6) NOT NULL,
    read_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_member_notification_member_id_notification_key UNIQUE (member_id, notification_key),
    CONSTRAINT fk_member_notification_member FOREIGN KEY (member_id) REFERENCES member (id),
    INDEX idx_member_notification_member_id_sent_at (member_id, sent_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
