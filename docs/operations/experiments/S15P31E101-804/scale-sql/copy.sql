-- one replica k (replace __K__): member offset k*1e6, meal id offset k*1e7
USE kkugi_ch06_scale;
SET @k = __K__;
SET @mo = @k * 1000000;
SET @io = @k * 10000000;
INSERT INTO meal SELECT id + @io, member_id + @mo, deleted_at, created_at FROM b_meal;
INSERT INTO meal_item SELECT meal_id + @io, item_order, grams, protein_g_per_100g FROM b_item;
INSERT INTO event_publication (handler_id, payload, attempts, next_attempt_at, processed_at)
  SELECT handler_id,
         CASE WHEN JSON_CONTAINS_PATH(payload, 'one', '$.mealId')
              THEN JSON_SET(payload, '$.memberId', CAST(JSON_EXTRACT(payload, '$.memberId') AS UNSIGNED) + @mo, '$.mealId', CAST(JSON_EXTRACT(payload, '$.mealId') AS UNSIGNED) + @io)
              ELSE JSON_SET(payload, '$.memberId', CAST(JSON_EXTRACT(payload, '$.memberId') AS UNSIGNED) + @mo) END,
         attempts, next_attempt_at, processed_at FROM b_ep;
INSERT INTO member_badge (member_id, badge_id) SELECT member_id + @mo, badge_id FROM b_badge;
INSERT INTO member_notification (member_id, notification_key) SELECT member_id + @mo, notification_key FROM b_note;
