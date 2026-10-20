-- Workout 종목 기록 기준 확장(D24-D26). 기존 V와 ID를 보존한다.
-- 미이관 비활성 행을 위해 NULL을 허용하며 기본값이나 전체 NOT NULL을 추가하지 않는다.
-- active 종목의 값은 뒤에 적용되는 R__workout_exercise_seed.sql이 채운다.
ALTER TABLE exercise
    ADD COLUMN record_type VARCHAR(30) NULL,
    ADD COLUMN weight_type VARCHAR(30) NULL,
    ADD CONSTRAINT ck_exercise_recording_metadata CHECK (
        (record_type IS NULL AND weight_type IS NULL)
        OR (
            record_type IS NOT NULL AND weight_type IS NOT NULL
            AND (
                (record_type = 'WEIGHT_REPS' AND weight_type IN ('EXTERNAL', 'ADDITIONAL', 'ASSISTANCE'))
                OR (record_type IN ('REPS', 'DURATION') AND weight_type = 'NONE')
            )
        )
    );
