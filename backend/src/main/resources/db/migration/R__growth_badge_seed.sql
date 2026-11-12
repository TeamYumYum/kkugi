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
    ('WORKOUT_VOLUME_1000', '기린 한 마리', '누적 운동 볼륨 1,000kg을 달성했어요', 'WORKOUT', 'VOLUME_KG', 1000),
    ('WORKOUT_VOLUME_5000', '코끼리 한 마리', '누적 운동 볼륨 5,000kg을 달성했어요', 'WORKOUT', 'VOLUME_KG', 5000),
    ('WORKOUT_VOLUME_50000', '비행기 한 대', '누적 운동 볼륨 50,000kg을 달성했어요', 'WORKOUT', 'VOLUME_KG', 50000),
    ('WORKOUT_VOLUME_500000', '빌딩 한 채', '누적 운동 볼륨 500,000kg을 달성했어요', 'WORKOUT', 'VOLUME_KG', 500000),
    ('DIET_PROTEIN_500', '첫 닭가슴살', '단백질을 누적 500g 기록했어요', 'DIET', 'PROTEIN_G', 500),
    ('DIET_PROTEIN_3000', '닭가슴살 러버', '단백질을 누적 3,000g 기록했어요', 'DIET', 'PROTEIN_G', 3000),
    ('DIET_PROTEIN_15000', '닭가슴살 장인', '단백질을 누적 15,000g 기록했어요', 'DIET', 'PROTEIN_G', 15000),
    ('DIET_PROTEIN_50000', '닭가슴살 농장주', '단백질을 누적 50,000g 기록했어요', 'DIET', 'PROTEIN_G', 50000)
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    description = VALUES(description),
    category = VALUES(category),
    condition_kind = VALUES(condition_kind),
    threshold = VALUES(threshold);
