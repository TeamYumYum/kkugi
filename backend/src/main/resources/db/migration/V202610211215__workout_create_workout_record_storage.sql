-- 완료 기록은 원본 루틴·일정과 분리한다. 삭제 후에는 UUID·소유 식별 행만 남긴다(D45-D50).
CREATE TABLE workout_session (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    client_uuid CHAR(36) NOT NULL,
    member_id BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_workout_session_client_uuid UNIQUE (client_uuid),
    CONSTRAINT ck_workout_session_member CHECK (member_id > 0),
    INDEX idx_workout_session_member_id_deleted_at (member_id, deleted_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE workout_record (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    session_id BIGINT UNSIGNED NOT NULL,
    routine_id BIGINT UNSIGNED NULL,
    schedule_id BIGINT UNSIGNED NULL,
    scheduled_date_snapshot DATE NULL,
    routine_name_snapshot VARCHAR(100) NULL,
    started_at DATETIME(6) NOT NULL,
    ended_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_workout_record_session_id UNIQUE (session_id),
    CONSTRAINT fk_workout_record_workout_session FOREIGN KEY (session_id) REFERENCES workout_session (id),
    CONSTRAINT ck_workout_record_times CHECK (ended_at >= started_at),
    CONSTRAINT ck_workout_record_origin CHECK (
        (routine_id IS NULL AND routine_name_snapshot IS NULL AND schedule_id IS NULL AND scheduled_date_snapshot IS NULL)
        OR (routine_id IS NOT NULL AND routine_id > 0 AND routine_name_snapshot IS NOT NULL
            AND TRIM(routine_name_snapshot) <> '' AND (
                (schedule_id IS NULL AND scheduled_date_snapshot IS NULL)
                OR (schedule_id IS NOT NULL AND schedule_id > 0 AND scheduled_date_snapshot IS NOT NULL)
            ))
    ),
    INDEX idx_workout_record_started_at_session_id (started_at, session_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE workout_record_exercise (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    record_id BIGINT UNSIGNED NOT NULL,
    composition VARCHAR(30) NOT NULL,
    sort_order INT NOT NULL,
    origin_start_order INT NULL,
    exercise_id BIGINT UNSIGNED NOT NULL,
    exercise_name VARCHAR(100) NOT NULL,
    record_type VARCHAR(30) NOT NULL,
    weight_type VARCHAR(30) NOT NULL,
    rest_seconds INT NOT NULL,
    is_skipped TINYINT(1) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_workout_record_exercise_record_id_composition_sort_order UNIQUE (record_id, composition, sort_order),
    CONSTRAINT fk_workout_record_exercise_workout_record FOREIGN KEY (record_id) REFERENCES workout_record (id),
    CONSTRAINT fk_workout_record_exercise_exercise FOREIGN KEY (exercise_id) REFERENCES exercise (id),
    CONSTRAINT ck_workout_record_exercise_order CHECK (sort_order > 0 AND (origin_start_order IS NULL OR origin_start_order > 0)),
    CONSTRAINT ck_workout_record_exercise_name CHECK (TRIM(exercise_name) <> ''),
    CONSTRAINT ck_workout_record_exercise_rest CHECK (rest_seconds BETWEEN 0 AND 3600),
    CONSTRAINT ck_workout_record_exercise_composition CHECK (
        composition = 'PERFORMED' OR (composition = 'START' AND origin_start_order IS NULL AND is_skipped = 0)
    ),
    CONSTRAINT ck_workout_record_exercise_skipped CHECK (is_skipped IN (0, 1)),
    CONSTRAINT ck_workout_record_exercise_policy CHECK (
        (record_type = 'WEIGHT_REPS' AND weight_type IN ('EXTERNAL', 'ADDITIONAL', 'ASSISTANCE'))
        OR (record_type IN ('REPS', 'DURATION') AND weight_type = 'NONE')
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE workout_record_set (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    record_exercise_id BIGINT UNSIGNED NOT NULL,
    set_no INT NOT NULL,
    origin_start_set_no INT NULL,
    target_weight_kg DECIMAL(8,2) NULL,
    target_reps INT NULL,
    target_duration_seconds INT NULL,
    weight_kg DECIMAL(8,2) NULL,
    reps INT NULL,
    duration_seconds INT NULL,
    status VARCHAR(30) NOT NULL,
    completed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_workout_record_set_record_exercise_id_set_no UNIQUE (record_exercise_id, set_no),
    CONSTRAINT fk_workout_record_set_workout_record_exercise FOREIGN KEY (record_exercise_id) REFERENCES workout_record_exercise (id),
    CONSTRAINT ck_workout_record_set_order CHECK (set_no > 0 AND (origin_start_set_no IS NULL OR origin_start_set_no > 0)),
    CONSTRAINT ck_workout_record_set_ranges CHECK (
        (target_weight_kg IS NULL OR target_weight_kg BETWEEN 0 AND 1000)
        AND (weight_kg IS NULL OR weight_kg BETWEEN 0 AND 1000)
        AND (target_reps IS NULL OR target_reps BETWEEN 1 AND 999)
        AND (reps IS NULL OR reps BETWEEN 1 AND 999)
        AND (target_duration_seconds IS NULL OR target_duration_seconds BETWEEN 1 AND 86400)
        AND (duration_seconds IS NULL OR duration_seconds BETWEEN 1 AND 86400)
    ),
    CONSTRAINT ck_workout_record_set_target CHECK (
        (target_reps IS NOT NULL AND target_duration_seconds IS NULL)
        OR (target_duration_seconds IS NOT NULL AND target_reps IS NULL AND target_weight_kg IS NULL)
    ),
    CONSTRAINT ck_workout_record_set_actual CHECK (
        (status IN ('PENDING', 'SKIPPED') AND weight_kg IS NULL AND reps IS NULL
            AND duration_seconds IS NULL AND completed_at IS NULL)
        OR (status = 'COMPLETED' AND completed_at IS NOT NULL AND (
            (target_reps IS NOT NULL AND reps IS NOT NULL AND duration_seconds IS NULL AND (
                (target_weight_kg IS NULL AND weight_kg IS NULL)
                OR (target_weight_kg IS NOT NULL AND weight_kg IS NOT NULL)
            ))
            OR (target_duration_seconds IS NOT NULL AND duration_seconds IS NOT NULL AND weight_kg IS NULL AND reps IS NULL)
        ))
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
