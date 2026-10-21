-- 재사용 루틴과 세트별 목표(D01·D15·D24-D27). 일정·완료 기록은 별도 업무에서 연결한다.
CREATE TABLE routine (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id  BIGINT UNSIGNED NOT NULL,
    name       VARCHAR(50)     NOT NULL,
    created_at DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX idx_routine_member_id_id (member_id, id),
    CONSTRAINT ck_routine_name CHECK (CHAR_LENGTH(TRIM(name)) BETWEEN 1 AND 50)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE routine_exercise (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    routine_id   BIGINT UNSIGNED NOT NULL,
    exercise_id  BIGINT UNSIGNED NOT NULL,
    sort_order   INT             NOT NULL,
    rest_seconds INT             NOT NULL,
    record_type  VARCHAR(30)     NOT NULL,
    weight_type  VARCHAR(30)     NOT NULL,
    created_at   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX idx_routine_exercise_routine_id_sort_order (routine_id, sort_order),
    INDEX idx_routine_exercise_exercise_id (exercise_id),
    CONSTRAINT fk_routine_exercise_routine FOREIGN KEY (routine_id) REFERENCES routine(id),
    CONSTRAINT fk_routine_exercise_exercise FOREIGN KEY (exercise_id) REFERENCES exercise(id),
    CONSTRAINT ck_routine_exercise_sort_order CHECK (sort_order >= 1),
    CONSTRAINT ck_routine_exercise_rest CHECK (rest_seconds BETWEEN 0 AND 3600),
    CONSTRAINT ck_routine_exercise_policy CHECK (
        (record_type = 'WEIGHT_REPS' AND weight_type IN ('EXTERNAL', 'ADDITIONAL', 'ASSISTANCE'))
        OR (record_type IN ('REPS', 'DURATION') AND weight_type = 'NONE')
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE routine_set_target (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    routine_exercise_id     BIGINT UNSIGNED NOT NULL,
    set_no                  INT             NOT NULL,
    target_weight_kg        DECIMAL(8,2)     NULL,
    target_reps             INT             NULL,
    target_duration_seconds INT             NULL,
    created_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX idx_routine_set_target_routine_exercise_id_set_no (routine_exercise_id, set_no),
    CONSTRAINT fk_routine_set_target_routine_exercise FOREIGN KEY (routine_exercise_id) REFERENCES routine_exercise(id),
    CONSTRAINT ck_routine_set_target_set_no CHECK (set_no >= 1),
    CONSTRAINT ck_routine_set_target_weight CHECK (target_weight_kg IS NULL OR target_weight_kg BETWEEN 0 AND 1000),
    CONSTRAINT ck_routine_set_target_reps CHECK (target_reps IS NULL OR target_reps BETWEEN 1 AND 999),
    CONSTRAINT ck_routine_set_target_duration CHECK (target_duration_seconds IS NULL OR target_duration_seconds BETWEEN 1 AND 86400)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
