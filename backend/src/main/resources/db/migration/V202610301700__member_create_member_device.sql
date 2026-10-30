-- 알림을 받을 기기(논리 ERD 2장, 모델 문서 2.2 "알림을 받을 기기", REQ-MEMBER-12, S15P31E101-361 플랜 D1·D2).
-- 폰 하나에 행 하나다. install_id는 Firebase 설치 ID이고, install_id와 fcm_token은 각각 유일하다(Q-MEMBER-15).
-- 회원과 같은 도메인이라 member_id에 외래 키를 선언한다. 회원 행은 탈퇴해도 지워지지 않으므로 탈퇴를 막지 않는다.

CREATE TABLE member_device (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id   BIGINT UNSIGNED NOT NULL,
    install_id  VARCHAR(64)     NOT NULL,
    fcm_token   VARCHAR(512)    NOT NULL,
    created_at  DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_device_install_id (install_id),
    UNIQUE KEY uk_member_device_fcm_token (fcm_token),
    KEY idx_member_device_member_id (member_id),
    CONSTRAINT fk_member_device_member FOREIGN KEY (member_id) REFERENCES member (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
