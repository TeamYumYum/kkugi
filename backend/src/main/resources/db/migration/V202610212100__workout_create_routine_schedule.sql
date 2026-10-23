-- 완료 연결이 없는 일정은 루틴과 함께 삭제하고, 완료 일정은 루틴 참조만 분리한다.
CREATE TABLE routine_schedule (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    member_id BIGINT UNSIGNED NOT NULL,
    routine_id BIGINT UNSIGNED NULL,
    scheduled_date DATE NOT NULL,
    completed_session_id BIGINT UNSIGNED NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_routine_schedule_completed_session_id UNIQUE (completed_session_id),
    CONSTRAINT fk_routine_schedule_routine FOREIGN KEY (routine_id) REFERENCES routine (id),
    CONSTRAINT fk_routine_schedule_workout_session FOREIGN KEY (completed_session_id) REFERENCES workout_session (id),
    CONSTRAINT ck_routine_schedule_member CHECK (member_id > 0),
    CONSTRAINT ck_routine_schedule_reference CHECK (routine_id IS NOT NULL OR completed_session_id IS NOT NULL),
    INDEX idx_routine_schedule_member_id_scheduled_date_id (member_id, scheduled_date, id),
    INDEX idx_routine_schedule_routine_id_id (routine_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
