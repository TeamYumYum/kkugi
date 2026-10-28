-- Member 프로필 그림(논리 ERD 2장, Q-MEMBER-14 2026-10-28 다시 정함, S15P31E101-336 플랜 D1).
-- 정해진 꾸기 그림 묶음의 enum 이름을 넣는다. 기존 회원은 열을 추가할 때 기본값인 정면 그림(FRONT)으로 채워진다.

ALTER TABLE member_profile
    ADD COLUMN avatar VARCHAR(30) NOT NULL DEFAULT 'FRONT' AFTER health_goal;
