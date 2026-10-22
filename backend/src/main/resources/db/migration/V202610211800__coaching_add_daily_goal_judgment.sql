-- Coaching 하루 목표 판정 결과(논리 ERD 5장, 모델 문서 2.2, REQ-COACH-11, S15P31E101-167).
-- 판정은 그날이 끝난 뒤 한 번이고 뒤집지 않는다. NULL 허용 칸만 더하므로 기존 행과 코드에 하위 호환이다.
-- is_achieved가 NULL이면 판정 전이다. intake_kcal은 판정할 때 읽은 섭취이고, Meal 공개 조회가 정수를 주므로 INT다(ERD 5장 예외).

ALTER TABLE daily_goal
    ADD COLUMN is_achieved  BOOLEAN     NULL,
    ADD COLUMN judged_at    DATETIME(6) NULL,
    ADD COLUMN intake_kcal  INT         NULL;
