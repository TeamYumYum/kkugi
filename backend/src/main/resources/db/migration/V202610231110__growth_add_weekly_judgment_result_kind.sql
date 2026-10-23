-- Growth 주간 판정 기록에 결과 종류와 갱신 시각을 더한다(S15P31E101-225, REQ-GROWTH-07·13, ADR-0029).
-- 문의 복구(Q-GROWTH-13)를 반영하려면 같은 주의 기존 행을 미달성에서 달성으로 바꿔야 한다. 그 출처를 구분하는 칸이 result_kind다.
-- INITIAL은 Coaching이 보낸 일반 판정, RECOVERY는 운영이 확인한 복구다. 복구는 달성 방향으로만 가고 일반 결과가 복구를 덮지 못한다.
-- 기존 행은 모두 일반 판정이므로 DEFAULT 'INITIAL'로 채운다. DEFAULT가 있어 구버전 코드의 INSERT도 그대로 성공한다(하위 호환).
-- 열거 값은 대문자 SNAKE_CASE 문자열이고 MySQL ENUM 타입은 쓰지 않는다(스키마 규칙 1장·2장).
--
-- 이 파일은 V202610191800__growth_create_growth_tables.sql 머리 주석의 "판정 기록은 만든 뒤 바뀌지 않으므로 updated_at을 두지 않는다"를
-- growth_weekly_judgment에 한해 대체한다. growth_daily_judgment와 DailyJudgment의 불변 규칙은 그대로다(Q-GROWTH-13 식단 항목).
-- 병합된 마이그레이션은 고치지 않는 규칙(스키마 규칙 7장)에 따라 그 파일을 수정하지 않고 여기에 적는다.
--
-- updated_at의 기존 행 값은 이 ALTER의 실행 시각이 된다. created_at과 맞추는 백필은 다음 파일에서 한다
-- (스키마 변경과 데이터 변경을 섞지 않는다, 스키마 규칙 7장).

ALTER TABLE growth_weekly_judgment
    ADD COLUMN result_kind VARCHAR(30) NOT NULL DEFAULT 'INITIAL',
    ADD COLUMN updated_at  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6);
