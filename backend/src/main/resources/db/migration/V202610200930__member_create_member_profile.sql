-- Member 프로필(논리 ERD 2장, 모델 문서 2.2, Q-MEMBER-04·12). 회원과 1:1이고 온보딩을 마칠 때 한 행이 생긴다.
-- 키는 member_id이고 같은 도메인 참조라 외래 키를 선언한다. 닉네임은 member.nickname에 둔다(S15P31E101-132 플랜 D2).

CREATE TABLE member_profile (
    member_id       BIGINT UNSIGNED NOT NULL,
    gender          VARCHAR(30)     NOT NULL,
    birth_date      DATE            NOT NULL,
    height_cm       DECIMAL(8, 2)   NOT NULL,
    weight_kg       DECIMAL(8, 2)   NOT NULL,
    activity_level  VARCHAR(30)     NOT NULL,
    health_goal     VARCHAR(30)     NOT NULL,
    created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (member_id),
    CONSTRAINT fk_member_profile_member FOREIGN KEY (member_id) REFERENCES member (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
