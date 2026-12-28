-- Workout 회원별 저장 잠금 행. 운동 기록 저장이 이 행을 먼저 잠가 같은 회원의 저장을 한 번에 하나씩 처리한다.
-- 아직 없는 UUID나 개인 기록을 FOR UPDATE로 찾으면 InnoDB는 빈 구간을 잠근다. 빈 구간 잠금은 서로 막지 않으므로,
-- 두 저장이 같은 구간을 함께 잠근 뒤 INSERT하면 데드락이 난다. 항상 있는 행을 유일 키로 잠그면 빈 구간을 잠그지 않는다.
-- 다른 컨텍스트의 테이블을 잠금용으로 쓰지 않는다. 이 테이블은 Workout 소유다.
--
-- member_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다(스키마 규칙 5장). 행의 값은 바뀌지 않으므로 updated_at을 두지 않는다(3장).

CREATE TABLE workout_member_lock (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id  BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_workout_member_lock_member_id (member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
