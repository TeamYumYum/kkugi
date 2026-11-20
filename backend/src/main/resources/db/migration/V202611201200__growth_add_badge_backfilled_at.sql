-- 뱃지 정의에 "기존 회원 확인을 마친 시각"을 더한다(S15P31E101-790 플랜 D12, REQ-GROWTH-08).
-- 성장 조회가 놓친 뱃지를 주던 경로를 없앴으므로, 새 정의가 생기면 서버 시작 처리(BadgeBackfillService)가 기존 회원에게 지급한다.
-- backfilled_at이 NULL이면 아직 확인하지 않은 정의다. 시드(R__growth_badge_seed.sql)가 새 정의를 넣으면 이 칸이 비어 있어 감지된다.
-- 처리가 실패 없이 끝나면 그 시각을 채운다.
--
-- 기존 줄은 NULL로 둔다. 첫 배포 때 기존 정의도 한 번 확인한다는 결정이다(사용자 결정, 2026-11-20).
-- 시드의 ON DUPLICATE KEY UPDATE는 이 칸을 건드리지 않으므로 반복 적용해도 채운 시각이 지워지지 않는다.
-- NULL을 허용하는 칸 추가라 구버전 코드의 INSERT와 조회가 그대로 성공한다(확장, 스키마 규칙 7장 하위 호환).
-- 테스트(H2)는 Flyway를 끄고 entity로 스키마를 만들므로 이 파일을 돌리지 않는다(ADR-0017).

ALTER TABLE badge
    ADD COLUMN backfilled_at DATETIME(6) NULL;
