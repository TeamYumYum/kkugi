-- 운동 그림 파일 이름(S15P31E101-264). 파일은 classpath exercise-images/에 있고 /api/v1/exercise-images/{파일 이름}으로 제공한다.
-- 그림이 없는 운동이 있어 NULL을 허용한다. 값은 뒤에 적용되는 R__workout_exercise_seed.sql이 채운다.
ALTER TABLE exercise
    ADD COLUMN start_image VARCHAR(50) NULL,
    ADD COLUMN end_image VARCHAR(50) NULL;
