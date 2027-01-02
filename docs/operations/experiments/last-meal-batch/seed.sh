#!/bin/bash
# 사용법: seed.sh <회원 수>
# 만들 추천이 없는 회원을 perf-mysql의 nyamnyam DB에 넣는다. 로컬 측정용이며 그 DB의 추천과 하루 목표를 모두 지우고 ID 1000 초과 회원의 데이터를 지운다.
# ID 1000 이하 회원과 계획이 하나 이상 있어야 한다. 그 계획과 상태 값을 복사한다.
# 구성: 오늘 추천 있음 40%, 오늘 식사 없음 35%, 14:30에 먹음 15%, 남은 열량 초과 10%
set -euo pipefail
N=$1
docker exec -i perf-mysql mysql -uroot -px nyamnyam 2>/dev/null <<S
SET SESSION cte_max_recursion_depth=100000;
DELETE FROM last_meal_recommendation; DELETE i FROM meal_item i JOIN meal m ON m.id=i.meal_id WHERE m.member_id>1000; DELETE FROM meal WHERE member_id>1000; DELETE FROM daily_goal; DELETE FROM program WHERE member_id>1000; DELETE FROM member WHERE id>1000;
CREATE TABLE IF NOT EXISTS tmp_b(n INT PRIMARY KEY); INSERT IGNORE INTO tmp_b WITH RECURSIVE s AS (SELECT 1 n UNION ALL SELECT n+1 FROM s WHERE n<20000) SELECT n FROM s;
INSERT INTO member(id,nickname,status,role,onboarded_at) SELECT 1000+n,CONCAT('b',n),(SELECT status FROM (SELECT status FROM member LIMIT 1) z),'USER',NOW() FROM tmp_b WHERE n<=$N;
INSERT INTO program(member_id,target_kcal,carb_ratio,protein_ratio,fat_ratio,calc_input,source,started_on,estimate,basis) SELECT 1000+n,p.target_kcal,p.carb_ratio,p.protein_ratio,p.fat_ratio,p.calc_input,p.source,p.started_on,p.estimate,p.basis FROM tmp_b JOIN (SELECT * FROM program ORDER BY id LIMIT 1) p WHERE n<=$N;
INSERT INTO daily_goal(member_id,goal_date,target_kcal) SELECT member_id,CURDATE(),target_kcal FROM program;
INSERT INTO last_meal_recommendation(member_id,recommendation_date,status,target_kcal,carb_percent,protein_percent,fat_percent,intake_kcal,intake_carb_g,intake_protein_g,intake_fat_g,attempt_count) SELECT member_id,CURDATE(),'GOAL_MET',1914,36,32,32,1900,1,1,1,1 FROM program WHERE member_id<=1000 OR MOD(member_id,100)<40;
INSERT INTO meal(client_uuid,member_id,eaten_at,meal_type,version,created_at,updated_at) SELECT UUID(),1000+n,ADDTIME(CURDATE(),IF(MOD(n,100) BETWEEN 75 AND 89,'14:30:00','08:00:00')),'LUNCH',0,NOW(6),NOW(6) FROM tmp_b WHERE n<=$N AND (MOD(n,100)<40 OR MOD(n,100)>=75);
INSERT INTO meal_item(meal_id,item_order,food_id,food_name,grams,kcal_per_100g,carbohydrate_g_per_100g,protein_g_per_100g,fat_g_per_100g) SELECT m.id,i.n-1,f.id,f.name,50,f.kcal_per_100g,f.carbohydrate_g_per_100g,f.protein_g_per_100g,f.fat_g_per_100g FROM meal m JOIN tmp_b i ON i.n<=3 JOIN food f ON f.id=10+i.n WHERE m.member_id>1000;
UPDATE shedlock SET lock_until=NOW(3)-INTERVAL 1 HOUR WHERE name='coaching.last-meal';
ANALYZE TABLE program,daily_goal,meal,meal_item,last_meal_recommendation;
S
