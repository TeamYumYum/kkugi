-- 테스트(H2)는 entity로 스키마를 만든다. shedlock은 entity가 아니라서 여기서 만든다(S15P31E101-509). 운영은 Flyway V202611051200
CREATE TABLE IF NOT EXISTS shedlock (
    name        VARCHAR(64)  NOT NULL,
    lock_until  TIMESTAMP(6) NOT NULL,
    locked_at   TIMESTAMP(6) NOT NULL,
    locked_by   VARCHAR(255) NOT NULL,
    PRIMARY KEY (name)
);
