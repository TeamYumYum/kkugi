-- 기존 온보딩 회원의 첫 체중 기록(S15P31E101-230, 모델 문서 docs/design/models/coaching.md 2.2).
-- 현재 몸무게는 Coaching 체중 기록이 갖는다. 이 파일 전에 온보딩한 회원은 첫 기록이 없을 수 있어, 체중 기록이 하나도 없는 회원에게만
-- 온보딩 날짜와 프로필 몸무게(시작 체중)로 한 건을 넣는다. 출처는 ONBOARDING이다.
-- 쓰는 테이블은 Coaching의 weight_record 하나이고, member·member_profile은 한 번 읽기만 한다(플랜 U2).
-- onboarded_at은 한국 시간으로 저장되므로(serverTimezone=Asia/Seoul) 날짜를 그대로 쓴다.
-- NOT EXISTS로 고르므로 다시 실행해도 행이 늘지 않는다(스키마 규칙 7장 데이터 이관).

INSERT INTO weight_record (member_id, recorded_on, weight_kg, source)
SELECT m.id, DATE(m.onboarded_at), p.weight_kg, 'ONBOARDING'
FROM member m
JOIN member_profile p ON p.member_id = m.id
WHERE m.onboarded_at IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM weight_record w WHERE w.member_id = m.id);
