-- code를 유지하여 표시명 보정이나 반복 적용이 기존 획득의 종류·시각을 바꾸지 않게 한다.
INSERT INTO badge (code, name, description, category, condition_kind, threshold)
VALUES
    ('DIET_STREAK_3_DAYS', '식단 3일', '식단 목표를 3일 연속 달성했어요', 'DIET', 'STREAK_DAYS', 3),
    ('DIET_STREAK_7_DAYS', '식단 7일', '식단 목표를 7일 연속 달성했어요', 'DIET', 'STREAK_DAYS', 7),
    ('DIET_STREAK_30_DAYS', '식단 30일', '식단 목표를 30일 연속 달성했어요', 'DIET', 'STREAK_DAYS', 30),
    ('DIET_STREAK_100_DAYS', '식단 100일', '식단 목표를 100일 연속 달성했어요', 'DIET', 'STREAK_DAYS', 100)
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    description = VALUES(description),
    category = VALUES(category),
    condition_kind = VALUES(condition_kind),
    threshold = VALUES(threshold);
