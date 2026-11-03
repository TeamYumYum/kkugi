-- 이 칸은 식단이면 일 수, 운동이면 주 수를 담는다(S15P31E101-451). 이름에 단위를 박아 두면 뜻과 어긋나므로 단위를 뺀다.
-- 값 이행은 없다. 유일 제약과 외래 키는 컬럼 이름 변경의 영향을 받지 않는다.
ALTER TABLE member_badge RENAME COLUMN evidence_streak_days TO evidence_streak_count;
