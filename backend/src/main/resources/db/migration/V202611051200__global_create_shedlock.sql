-- 정해진 시각 작업의 잠금(S15P31E101-509). 블루그린 전환 중 두 인스턴스가 같은 작업을 동시에 시작하면 한쪽만 돌게 한다.
-- 칸 이름과 기본 키(name)는 ShedLock이 정한다. 기본 키 id 규칙의 예외다.
-- lock_until·locked_at은 ShedLock이 DB 시계(UTC_TIMESTAMP)로 쓰므로 UTC 값이다. 다른 테이블의 한국 시간 규칙의 예외다.
CREATE TABLE shedlock (
    name        VARCHAR(64)  NOT NULL,
    lock_until  DATETIME(6)  NOT NULL,
    locked_at   DATETIME(6)  NOT NULL,
    locked_by   VARCHAR(255) NOT NULL,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
