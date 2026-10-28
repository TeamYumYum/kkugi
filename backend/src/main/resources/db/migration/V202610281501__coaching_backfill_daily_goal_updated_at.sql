-- 앞 파일(V202610281500)이 더한 daily_goal.updated_at의 기존 행 값을 마지막 갱신 시각으로 맞춘다(S15P31E101-321).
-- ALTER가 기존 행에 넣는 값은 ALTER 실행 시각이다. 판정된 행은 판정할 때 마지막으로 바뀌었으므로 judged_at, 판정 전 행은 created_at이다.
-- 두 칸 모두 한국 시각이다. 다시 계산으로 목표가 바뀐 시각은 남아 있지 않아 되살리지 못한다(플랜 D3).
-- 스키마 변경(앞 파일)과 데이터 변경(이 파일)을 섞지 않는다(스키마 규칙 7장).
--
-- UPDATE가 updated_at을 명시적으로 지정하므로 ON UPDATE CURRENT_TIMESTAMP(6)가 끼어들지 않는다(MySQL 동작).
-- WHERE로 이미 값이 같은 행을 건너뛰어 다시 실행해도 결과가 같다. Flyway V 파일은 한 번만 적용되지만 멱등하게 둔다(스키마 규칙 7장).

UPDATE daily_goal
SET updated_at = COALESCE(judged_at, created_at)
WHERE updated_at <> COALESCE(judged_at, created_at);
