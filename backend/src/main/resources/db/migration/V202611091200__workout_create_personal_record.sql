-- 같은 종목·횟수의 기준선과 PR을 추가만 하는 이력으로 보관한다.
CREATE TABLE personal_record (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id BIGINT UNSIGNED NOT NULL,
    exercise_id BIGINT UNSIGNED NOT NULL,
    reps INT NOT NULL,
    weight_kg DECIMAL(8,2) NOT NULL,
    kind VARCHAR(30) NOT NULL,
    session_id BIGINT UNSIGNED NOT NULL,
    achieved_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_personal_record_member_id_exercise_id_reps_weight_kg
        UNIQUE (member_id, exercise_id, reps, weight_kg),
    CONSTRAINT fk_personal_record_exercise FOREIGN KEY (exercise_id) REFERENCES exercise (id),
    CONSTRAINT fk_personal_record_workout_session FOREIGN KEY (session_id) REFERENCES workout_session (id),
    CONSTRAINT ck_personal_record_kind CHECK (kind IN ('BASELINE', 'RECORD')),
    CONSTRAINT ck_personal_record_member CHECK (member_id > 0),
    CONSTRAINT ck_personal_record_values CHECK (reps BETWEEN 1 AND 999 AND weight_kg BETWEEN 0 AND 1000),
    INDEX idx_personal_record_session_id (session_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
