-- 앞 파일(V202610231110)이 더한 growth_weekly_judgment.updated_at의 기존 행 값을 created_at으로 맞춘다(S15P31E101-225).
-- ALTER가 기존 행에 넣는 값은 ALTER 실행 시각이다. 그 행들은 아직 한 번도 갱신된 적이 없으므로 "만든 시각 = 마지막 갱신 시각"이 맞다.
-- 스키마 변경(앞 파일)과 데이터 변경(이 파일)을 섞지 않는다(스키마 규칙 7장).
--
-- UPDATE가 updated_at을 명시적으로 지정하므로 ON UPDATE CURRENT_TIMESTAMP(6)가 끼어들지 않는다(MySQL 동작).
-- WHERE로 이미 값이 같은 행을 건너뛰어 다시 실행해도 결과가 같다. Flyway V 파일은 한 번만 적용되지만 멱등하게 둔다(스키마 규칙 7장).

UPDATE growth_weekly_judgment
SET updated_at = created_at
WHERE updated_at <> created_at;
