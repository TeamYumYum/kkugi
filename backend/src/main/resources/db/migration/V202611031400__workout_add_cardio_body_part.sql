-- 운동 부위에 유산소(CARDIO)를 더한다(S15P31E101-487, docs/design/models/workout.md 1.2). 행은 R__workout_exercise_seed.sql이 넣는다.
-- MySQL DDL은 문장마다 커밋되므로 삭제와 추가를 한 문장에 둔다. 중간에 실패해도 제약이 없는 상태가 남지 않는다.
ALTER TABLE exercise
    DROP CHECK ck_exercise_body_part,
    ADD CONSTRAINT ck_exercise_body_part CHECK (body_part IN ('LOWER_BODY', 'BACK', 'CHEST', 'SHOULDER', 'ARM', 'CORE', 'CARDIO'));
