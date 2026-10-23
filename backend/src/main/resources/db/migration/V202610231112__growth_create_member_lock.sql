-- Growth 회원별 처리 잠금 행(S15P31E101-225 설계 9·10, 모델 문서 docs/design/models/growth.md 3장·4장).
-- 성장 시작(start)·하루 판정 반영·주간 판정 반영이 같은 회원에게 동시에 들어오면, 성장 기록이 아직 없는 순간을
-- 기존 낙관적 잠금(growth_record.version)이 보호하지 못한다. 보호할 행 자체가 없기 때문이다.
-- 그래서 회원당 한 행을 두고 세 경로가 모두 이 행을 PESSIMISTIC_WRITE로 잠근 뒤 처리해 회원별로 순서를 맞춘다.
-- 다른 도메인의 테이블을 잠금용으로 쓰지 않는다. 이 테이블은 Growth 소유다.
--
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다(스키마 규칙 5장). 회원당 하나임을 유일 제약으로 강제한다(4장).
-- 행의 값은 만든 뒤 바뀌지 않으므로 updated_at을 두지 않는다(3장). 잠금은 행의 존재와 잠금 자체로 동작하며 저장하는 상태가 없다.

CREATE TABLE growth_member_lock (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id  BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_growth_member_lock_member_id (member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
