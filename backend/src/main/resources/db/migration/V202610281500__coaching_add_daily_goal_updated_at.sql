-- 하루 목표에 갱신 시각을 더한다(S15P31E101-321, 논리 ERD 5장).
-- daily_goal 행은 자정 판정(S15P31E101-167)과 다시 계산(S15P31E101-313)으로 갱신되므로 updated_at을 둔다(스키마 규칙 2장).
--
-- updated_at의 기존 행 값은 이 ALTER의 실행 시각이 된다. 기존 행을 맞추는 백필은 다음 파일에서 한다
-- (스키마 변경과 데이터 변경을 섞지 않는다, 스키마 규칙 7장).

ALTER TABLE daily_goal
    ADD COLUMN updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6);
