-- PR 뱃지 네 종류의 획득 기록을 먼저 지운다(S15P31E101-635, Q-GROWTH-07).
DELETE FROM member_badge
WHERE badge_id IN (
    SELECT id FROM badge
    WHERE code IN ('WORKOUT_PR_1', 'WORKOUT_PR_5', 'WORKOUT_PR_20', 'WORKOUT_PR_50')
);

DELETE FROM badge
WHERE code IN ('WORKOUT_PR_1', 'WORKOUT_PR_5', 'WORKOUT_PR_20', 'WORKOUT_PR_50');
