-- usage: replace __SRC__ with the harness DB. Builds base copy of the harness rows (members >= 6,000,000).
DROP DATABASE IF EXISTS kkugi_ch06_scale;
CREATE DATABASE kkugi_ch06_scale;
USE kkugi_ch06_scale;
CREATE TABLE badge AS SELECT id, code, category, condition_kind, threshold FROM __SRC__.badge;
CREATE TABLE meal (id bigint unsigned PRIMARY KEY, member_id bigint unsigned, deleted_at datetime(6), created_at datetime(6) NOT NULL, KEY idx_meal_member_created (member_id, created_at));
CREATE TABLE meal_item (meal_id bigint unsigned NOT NULL, item_order int NOT NULL, grams int NOT NULL, protein_g_per_100g decimal(8,2), PRIMARY KEY (meal_id, item_order));
CREATE TABLE event_publication (id bigint unsigned AUTO_INCREMENT PRIMARY KEY, handler_id varchar(100) NOT NULL, payload json NOT NULL, attempts int NOT NULL, next_attempt_at datetime(6), processed_at datetime(6), KEY idx_ep (processed_at, next_attempt_at));
CREATE TABLE member_badge (id bigint unsigned AUTO_INCREMENT PRIMARY KEY, member_id bigint unsigned NOT NULL, badge_id bigint unsigned NOT NULL, UNIQUE KEY uk (member_id, badge_id));
CREATE TABLE member_notification (id bigint unsigned AUTO_INCREMENT PRIMARY KEY, member_id bigint unsigned NOT NULL, notification_key varchar(100) NOT NULL, UNIQUE KEY uk (member_id, notification_key));
CREATE TABLE b_meal AS SELECT id, member_id, deleted_at, created_at FROM __SRC__.meal WHERE member_id >= 6000000;
CREATE TABLE b_item AS SELECT i.meal_id, i.item_order, i.grams, i.protein_g_per_100g FROM __SRC__.meal_item i JOIN b_meal m ON m.id = i.meal_id;
CREATE TABLE b_ep AS SELECT handler_id, payload, attempts, next_attempt_at, processed_at FROM __SRC__.event_publication WHERE CAST(JSON_EXTRACT(payload, '$.memberId') AS UNSIGNED) >= 6000000;
CREATE TABLE b_badge AS SELECT member_id, badge_id FROM __SRC__.member_badge WHERE member_id >= 6000000;
CREATE TABLE b_note AS SELECT member_id, notification_key FROM __SRC__.member_notification WHERE member_id >= 6000000;
SELECT (SELECT COUNT(*) FROM b_meal) meals, (SELECT COUNT(*) FROM b_item) items, (SELECT COUNT(*) FROM b_ep) ep, (SELECT COUNT(*) FROM b_badge) badges, (SELECT COUNT(*) FROM b_note) notes;
