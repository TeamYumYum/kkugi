-- set-based reconciliation over the whole scaled DB, each step timed in microseconds
USE kkugi_ch06_scale;
SELECT COUNT(*) INTO @meals FROM meal;
SET @t = NOW(6);
SELECT COUNT(*) INTO @missing_processing FROM meal m
  LEFT JOIN (SELECT CAST(JSON_EXTRACT(payload, '$.mealId') AS UNSIGNED) meal_id, MAX(processed_at IS NOT NULL) ok
             FROM event_publication WHERE handler_id = 'growth.badge-award-on-meal-recorded' GROUP BY 1) e ON e.meal_id = m.id
  WHERE m.deleted_at IS NULL AND (e.ok IS NULL OR e.ok = 0);
SET @t_outbox = TIMESTAMPDIFF(MICROSECOND, @t, NOW(6)); SET @t = NOW(6);
SELECT COUNT(*) INTO @missing_grants FROM (
  SELECT p.member_id, b.id badge_id FROM
    (SELECT m.member_id, SUM(i.grams * i.protein_g_per_100g) / 100 protein FROM meal m JOIN meal_item i ON i.meal_id = m.id WHERE m.deleted_at IS NULL GROUP BY m.member_id) p
    JOIN badge b ON (b.category = 'DIET' AND b.condition_kind = 'PROTEIN_G' AND b.threshold <= p.protein) OR b.code = 'DIET_FIRST_RECORD') x
  LEFT JOIN member_badge mb ON mb.member_id = x.member_id AND mb.badge_id = x.badge_id WHERE mb.id IS NULL;
SET @t_grants = TIMESTAMPDIFF(MICROSECOND, @t, NOW(6)); SET @t = NOW(6);
SELECT COUNT(*) INTO @missing_notes FROM member_badge mb
  LEFT JOIN member_notification n ON n.member_id = mb.member_id AND n.notification_key = CONCAT('BADGE:', mb.badge_id) WHERE n.id IS NULL;
SET @t_notes = TIMESTAMPDIFF(MICROSECOND, @t, NOW(6)); SET @t = NOW(6);
SELECT COUNT(*) INTO @dup_grants FROM (SELECT 1 FROM member_badge GROUP BY member_id, badge_id HAVING COUNT(*) > 1) d;
SELECT COUNT(*) INTO @dup_notes FROM (SELECT 1 FROM member_notification GROUP BY member_id, notification_key HAVING COUNT(*) > 1) d;
SET @t_dups = TIMESTAMPDIFF(MICROSECOND, @t, NOW(6));
SELECT @meals meals, (SELECT COUNT(*) FROM event_publication) ep_rows, @missing_processing missing_processing, @missing_grants missing_grants, @missing_notes missing_notes, @dup_grants dup_grants, @dup_notes dup_notes,
  ROUND(@t_outbox/1e6,2) s_outbox, ROUND(@t_grants/1e6,2) s_grants, ROUND(@t_notes/1e6,2) s_notes, ROUND(@t_dups/1e6,2) s_dups, ROUND((@t_outbox+@t_grants+@t_notes+@t_dups)/1e6,2) s_total;
