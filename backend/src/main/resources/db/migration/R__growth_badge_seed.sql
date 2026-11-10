-- code를 유지하여 표시명 보정이나 반복 적용이 기존 획득의 종류·시각을 바꾸지 않게 한다.
INSERT INTO badge (code, name, description, category, condition_kind, threshold)
VALUES
    ('DIET_FIRST_RECORD', '첫 식사', '첫 식사를 기록했어요', 'DIET', 'FIRST_RECORD', 1),
    ('WORKOUT_FIRST_RECORD', '첫 운동', '첫 운동을 완료하고 기록했어요', 'WORKOUT', 'FIRST_RECORD', 1),
    ('DIET_STREAK_3_DAYS', '식단 3일', '식단 목표를 3일 연속 달성했어요', 'DIET', 'STREAK_DAYS', 3),
    ('DIET_STREAK_7_DAYS', '식단 7일', '식단 목표를 7일 연속 달성했어요', 'DIET', 'STREAK_DAYS', 7),
    ('DIET_STREAK_30_DAYS', '식단 30일', '식단 목표를 30일 연속 달성했어요', 'DIET', 'STREAK_DAYS', 30),
    ('DIET_STREAK_100_DAYS', '식단 100일', '식단 목표를 100일 연속 달성했어요', 'DIET', 'STREAK_DAYS', 100),
    ('WORKOUT_STREAK_1_WEEKS', '운동 1주', '주간 운동 목표를 1주 연속 달성했어요', 'WORKOUT', 'STREAK_WEEKS', 1),
    ('WORKOUT_STREAK_4_WEEKS', '운동 4주', '주간 운동 목표를 4주 연속 달성했어요', 'WORKOUT', 'STREAK_WEEKS', 4),
    ('WORKOUT_STREAK_12_WEEKS', '운동 12주', '주간 운동 목표를 12주 연속 달성했어요', 'WORKOUT', 'STREAK_WEEKS', 12),
    ('WORKOUT_STREAK_26_WEEKS', '운동 26주', '주간 운동 목표를 26주 연속 달성했어요', 'WORKOUT', 'STREAK_WEEKS', 26),
    ('WORKOUT_PR_1', '첫 PR', '처음으로 PR을 세웠어요', 'WORKOUT', 'PR_COUNT', 1),
    ('WORKOUT_PR_5', 'PR 5회', 'PR을 5회 세웠어요', 'WORKOUT', 'PR_COUNT', 5),
    ('WORKOUT_PR_20', 'PR 20회', 'PR을 20회 세웠어요', 'WORKOUT', 'PR_COUNT', 20),
    ('WORKOUT_PR_50', 'PR 50회', 'PR을 50회 세웠어요', 'WORKOUT', 'PR_COUNT', 50)
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    description = VALUES(description),
    category = VALUES(category),
    condition_kind = VALUES(condition_kind),
    threshold = VALUES(threshold);
