package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Payment;
import com.ssafy.kkugi.invariant.InvariantConfig.Gateway;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 불변식을 SQL로 적은 것. 각 쿼리는 어긴 행을 돌려준다. 번호는 불변식 목록과 같다.
 *
 * <p>{@link #ALWAYS}는 커밋된 상태마다 참이어야 하고, {@link #SETTLED}는 밀린 이벤트와 복구 작업이 끝난 뒤에 참이어야 한다. {@link
 * #TRIGGERS}는 되돌아가면 안 되는 변화라 MySQL 트리거가 일어난 순간 적는다.
 */
final class Rules {
    private Rules() {}

    static final Map<String, String> ALWAYS = new LinkedHashMap<>();
    static final Map<String, String> SETTLED = new LinkedHashMap<>();
    static final List<String> TRIGGERS = new ArrayList<>();

    static {
        // 결제·이용권
        ALWAYS.put(
                "P2",
                "select o.id, o.status from payment_order o where (o.status = 'PAID') <>"
                        + " (select count(*) = 1 from payment_ledger_entry l where l.payment_order_id = o.id)");
        ALWAYS.put(
                "P3",
                "select o.id from payment_order o join payment_ledger_entry l on l.payment_order_id = o.id"
                        + " where o.amount <> l.amount or o.order_no <> l.order_no or o.payment_key <> l.payment_key");
        SETTLED.put(
                "P4",
                "select o.id from payment_order o join member m on m.id = o.member_id"
                        + " where o.status = 'PAID' and m.status = 'ACTIVE' and (select count(*) from"
                        + " ai_routine_pass_entry e where e.entry_type = 'GRANT' and e.source_id = o.id"
                        + " and e.member_id = o.member_id and e.quantity = o.quantity) <> 1");
        ALWAYS.put(
                "P5",
                "select e.id from ai_routine_pass_entry e left join payment_order o on o.id = e.source_id"
                        + " where e.entry_type = 'GRANT' and (o.id is null or o.status <> 'PAID')");
        ALWAYS.put(
                "P8",
                "select id from payment_order where status in ('CONFIRMING','UNKNOWN') and next_check_at is null");
        ALWAYS.put(
                "P9",
                "select t.member_id from (select member_id, sum(q) q from (select member_id,"
                        + " if(entry_type = 'USE', -quantity, quantity) q from ai_routine_pass_entry"
                        + " union all select member_id, -balance from ai_routine_pass) u group by member_id) t"
                        + " where t.q <> 0");
        ALWAYS.put(
                "P11",
                "select r.id from ai_routine_pass_entry r where r.entry_type = 'RESTORE' and not exists"
                        + " (select 1 from ai_routine_pass_entry u where u.entry_type = 'USE'"
                        + " and u.source_id = r.source_id and u.member_id = r.member_id)");
        ALWAYS.put(
                "P12",
                "select j.id from ai_routine_recommendation_job j join ai_routine_pass_entry u on u.entry_type"
                        + " = 'USE' and u.source_id = j.id where j.status = 'FAILED' and not exists (select 1"
                        + " from ai_routine_pass_entry r where r.entry_type = 'RESTORE' and r.source_id = j.id)");
        SETTLED.put(
                "A3",
                "select r.id from correction_review r left join meal_photo_recognition p on p.id ="
                        + " r.photo_recognition_id left join meal m on m.photo_recognition_id = p.id where"
                        + " p.id is null or p.status <> 'RECOGNIZED' or m.id is null");
        // AI 루틴 추천
        ALWAYS.put(
                "R3",
                "select r.member_id, r.week_start_date from ai_routine_recommendation r group by r.member_id,"
                        + " r.week_start_date having count(*) > 5 + (select coalesce(sum(if(e.entry_type = 'USE',"
                        + " 1, -1)), 0) from ai_routine_pass_entry e join ai_routine_recommendation_job j on"
                        + " j.id = e.source_id join ai_routine_recommendation x on x.id = j.recommendation_id"
                        + " where e.entry_type in ('USE', 'RESTORE') and x.member_id = r.member_id"
                        + " and x.week_start_date = r.week_start_date)");
        ALWAYS.put(
                "R4",
                "select j.id from ai_routine_recommendation_job j left join ai_routine_recommendation r on r.id"
                        + " = j.recommendation_id where j.status = 'SUCCEEDED' and r.id is null union all"
                        + " select r.id from ai_routine_recommendation r where (select count(*) from"
                        + " ai_routine_recommendation_job j where j.recommendation_id = r.id"
                        + " and j.status = 'SUCCEEDED') <> 1");
        ALWAYS.put(
                "R6",
                "select member_id, week_start_date from ai_routine_recommendation group by member_id,"
                        + " week_start_date having max(ordinal) <> count(*) or min(ordinal) <> 1");
        // 운동
        ALWAYS.put(
                "W2",
                "select s.id from workout_session s where s.deleted_at is null and (select count(*) from"
                        + " workout_record r where r.session_id = s.id) <> 1");
        ALWAYS.put(
                "W3",
                "select r.id from workout_record r where not exists (select 1 from workout_record_exercise e"
                        + " join workout_record_set t on t.record_exercise_id = e.id where e.record_id = r.id"
                        + " and e.composition = 'PERFORMED' and t.status = 'COMPLETED')");
        ALWAYS.put(
                "W4",
                "select r.id from workout_record r join workout_session x on x.id = r.session_id join"
                        + " routine_schedule s on s.id = r.schedule_id and s.member_id = x.member_id where"
                        + " s.completed_session_id is null or s.completed_session_id <> r.session_id");
        ALWAYS.put(
                "W5",
                "select s.id from routine_schedule s join workout_session x on x.id = s.completed_session_id"
                        + " where s.member_id <> x.member_id");
        ALWAYS.put(
                "W6",
                "select s.id from routine_schedule s left join routine r on r.id = s.routine_id where"
                        + " s.completed_session_id is null and (r.id is null or r.member_id <> s.member_id)");
        ALWAYS.put(
                "W8",
                "select member_id, exercise_id, reps from personal_record where kind = 'BASELINE' group by"
                        + " member_id, exercise_id, reps having count(*) > 1");
        ALWAYS.put(
                "W9",
                "select n.id from personal_record n join personal_record p on p.member_id = n.member_id and"
                        + " p.exercise_id = n.exercise_id and p.reps = n.reps and p.id < n.id where"
                        + " n.kind = 'RECORD' and p.weight_kg >= n.weight_kg");
        ALWAYS.put(
                "W10",
                "select p.id from personal_record p join workout_session s on s.id = p.session_id where"
                        + " s.member_id <> p.member_id");
        ALWAYS.put(
                "W11",
                "select r.id from routine r where (select concat(count(*) > 0, max(sort_order) = count(*),"
                        + " count(distinct sort_order) = count(*)) from routine_exercise e where e.routine_id"
                        + " = r.id) <> '111' or (select count(*) from routine_exercise e where e.routine_id ="
                        + " r.id) = 0 union all select e.id from routine_exercise e where (select count(*) ="
                        + " 0 or max(set_no) <> count(*) or count(distinct set_no) <> count(*) from"
                        + " routine_set_target t where t.routine_exercise_id = e.id)");
        // 식사
        ALWAYS.put(
                "M3",
                "select m.id from meal m where not exists (select 1 from meal_item i where i.meal_id = m.id)");
        ALWAYS.put(
                "M8",
                "select m.id from meal m join meal_photo_recognition p on p.id = m.photo_recognition_id where"
                        + " m.member_id is not null and p.member_id is not null and m.member_id <> p.member_id");
        ALWAYS.put(
                "M10",
                "select m.id from meal m join meal_item i on i.meal_id = m.id join food f on f.id = i.food_id"
                        + " where f.owner_member_id is not null and f.owner_member_id <> m.member_id");
        ALWAYS.put(
                "M12",
                "select meal_id from meal_item where candidate_region_no is not null group by meal_id,"
                        + " candidate_region_no having count(*) > 1");
        // 목표·코칭
        ALWAYS.put(
                "C2",
                "select p.member_id from program p group by p.member_id having sum(p.ended_on is null) <> 1"
                        + " union all select p.member_id from program p where p.ended_on is not null and not"
                        + " exists (select 1 from program n where n.member_id = p.member_id and n.id > p.id"
                        + " and n.started_on = p.ended_on)");
        SETTLED.put(
                "C5",
                "select g.id, g.goal_date, g.target_kcal from daily_goal g where not exists (select 1 from"
                        + " program p where p.member_id = g.member_id and p.target_kcal = g.target_kcal and"
                        + " p.started_on <= g.goal_date and (p.ended_on is null or p.ended_on >="
                        + " g.goal_date)) and exists (select 1 from program p where p.member_id ="
                        + " g.member_id and p.started_on <= g.goal_date)");
        SETTLED.put(
                "C6",
                "select p.id from program p join member_profile m on m.member_id = p.member_id where p.ended_on"
                        + " is null and p.recalc_requested_at is null and p.source <> 'MANUAL' and"
                        + " (json_unquote(json_extract(p.calc_input, '$.gender')) <> m.gender or"
                        + " json_unquote(json_extract(p.calc_input, '$.birthDate')) <> date_format(m.birth_date,"
                        + " '%Y-%m-%d') or json_extract(p.calc_input, '$.heightCm') + 0 <> m.height_cm or"
                        + " json_unquote(json_extract(p.calc_input, '$.healthGoal')) <> m.health_goal or"
                        + " json_unquote(json_extract(p.calc_input, '$.activityLevel')) <> m.activity_level)");
        ALWAYS.put(
                "C9",
                "select member_id from weekly_workout_goal where is_first_week group by member_id having"
                        + " count(*) > 1");
        ALWAYS.put(
                "C12",
                "select id from weekly_workout_judgment where is_achieved <> (counted_count >= target_count)");
        ALWAYS.put(
                "C18",
                "select r.id from last_meal_recommendation r where r.refresh_count > 2 or (select count(*) from"
                        + " last_meal_refresh_page p where p.recommendation_id = r.id) > r.refresh_count");
        ALWAYS.put(
                "C19",
                "select r.id from last_meal_recommendation r where (r.status = 'RECOMMENDED' and r.food_id is"
                        + " null) or (r.status = 'GOAL_MET' and (r.food_id is not null or exists (select 1"
                        + " from last_meal_recommendation_item i where i.recommendation_id = r.id)))");
        // 성장·뱃지
        SETTLED.put(
                "G5",
                "select 'daily', d.id from daily_goal d join member m on m.id = d.member_id left join"
                        + " growth_daily_judgment g on g.member_id = d.member_id and g.goal_date = d.goal_date"
                        + " where m.status = 'ACTIVE' and d.is_achieved is not null and (g.id is null or"
                        + " g.is_achieved <> d.is_achieved) union all select 'weekly', w.id from"
                        + " weekly_workout_judgment w join member m on m.id = w.member_id left join"
                        + " growth_weekly_judgment g on g.member_id = w.member_id and g.week_start_date ="
                        + " w.week_start_date where m.status = 'ACTIVE' and (g.id is null or g.is_achieved <>"
                        + " w.is_achieved) union all select 'extra', g.id from growth_daily_judgment g left"
                        + " join daily_goal d on d.member_id = g.member_id and d.goal_date = g.goal_date"
                        + " where d.is_achieved is null");
        String hasBadge =
                " exists (select 1 from member_badge x where x.member_id = m.id and x.badge_id = b.id) ";
        SETTLED.put(
                "G7",
                "select m.id, b.code from member m join badge b on b.condition_kind = 'FIRST_RECORD' where"
                        + " m.status = 'ACTIVE' and not"
                        + hasBadge
                        + "and ((b.category = 'DIET' and exists (select 1 from meal f where f.member_id = m.id"
                        + " and f.deleted_at is null)) or (b.category = 'WORKOUT' and exists (select 1 from"
                        + " workout_session s where s.member_id = m.id and s.deleted_at is null)))"
                        + " union all select m.id, b.code from member m join badge b on b.condition_kind ="
                        + " 'FIRST_RECORD' where"
                        + hasBadge
                        + "and not (b.category = 'DIET' and exists (select 1 from meal f where f.member_id ="
                        + " m.id)) and not (b.category = 'WORKOUT' and exists (select 1 from workout_session s"
                        + " where s.member_id = m.id)) union all select m.id, b.code from member m join badge b"
                        + " on b.condition_kind = 'PROTEIN_G' where m.status = 'ACTIVE' and not"
                        + hasBadge
                        + "and b.threshold <= (select coalesce(sum(i.grams * i.protein_g_per_100g / 100), 0)"
                        + " from meal f join meal_item i on i.meal_id = f.id where f.member_id = m.id and"
                        + " f.deleted_at is null) union all select g.member_id, b.code from growth_record g"
                        + " join member m on m.id = g.member_id join badge b on b.condition_kind in"
                        + " ('STREAK_DAYS', 'STREAK_WEEKS') where"
                        + hasBadge
                        + "<> (if(b.category = 'DIET', g.diet_longest_days, g.workout_longest_weeks) >="
                        + " b.threshold)");
        SETTLED.put(
                "G8",
                "select x.id, b.code from member_badge x join member m on m.id = x.member_id join badge b on"
                        + " b.id = x.badge_id where m.status = 'ACTIVE' and b.condition_kind in"
                        + " ('FIRST_RECORD', 'VOLUME_KG', 'PROTEIN_G') and (select count(*) from"
                        + " member_notification n where n.member_id = x.member_id and n.notification_key ="
                        + " concat('BADGE:', b.id)) <> 1");
        SETTLED.put(
                "G9",
                "select m.id from member m left join growth_record g on g.member_id = m.id where m.status ="
                        + " 'ACTIVE' and m.onboarded_at is not null and (g.id is null or"
                        + " g.started_on <> date(m.onboarded_at))");
        // 회원
        ALWAYS.put(
                "B2",
                "select m.id from member m left join member_profile p on p.member_id = m.id where m.status ="
                        + " 'ACTIVE' and not ((m.onboarded_at is null and m.nickname is null and p.member_id is"
                        + " null) or (m.onboarded_at is not null and m.nickname is not null and p.member_id is"
                        + " not null))");
        ALWAYS.put(
                "B3",
                "select m.id from member m where m.status = 'DEACTIVATED' and (m.nickname is not null or exists"
                        + " (select 1 from member_profile p where p.member_id = m.id) or exists (select 1 from"
                        + " social_account p where p.member_id = m.id) or exists (select 1 from member_device p"
                        + " where p.member_id = m.id) or exists (select 1 from member_notification p where"
                        + " p.member_id = m.id))");
        // 이벤트
        ALWAYS.put(
                "E1",
                "select 'session', s.id from workout_session s join member m on m.id = s.member_id where not"
                        + " exists (select 1 from event_publication e where e.event_type like"
                        + " '%WorkoutSessionCompleted' and json_extract(e.payload, '$.sessionId') = s.id)"
                        + " union all select 'order', o.id from payment_order o where (o.status = 'PAID') <>"
                        + " exists (select 1 from event_publication e where e.event_type like"
                        + " '%PaymentCompleted' and json_extract(e.payload, '$.orderId') = o.id) union all"
                        + " select 'meal', f.id from meal f where not exists (select 1 from event_publication"
                        + " e where e.event_type like '%MealRecorded' and json_extract(e.payload, '$.mealId') ="
                        + " f.id) union all select 'day', d.id from daily_goal d where d.is_achieved is not"
                        + " null and not exists (select 1 from event_publication e where e.event_type like"
                        + " '%.DailyGoalJudged' and json_extract(e.payload, '$.memberId') = d.member_id and"
                        + " json_unquote(json_extract(e.payload, '$.goalDate')) = date_format(d.goal_date,"
                        + " '%Y-%m-%d')) union all select 'week', d.id from weekly_workout_judgment d where not"
                        + " exists (select 1 from event_publication e where e.event_type like"
                        + " '%WeeklyWorkoutGoalJudged' and json_extract(e.payload, '$.memberId') = d.member_id)");
        ALWAYS.put(
                "E2",
                "select id from event_publication where processed_at is null and next_attempt_at is null and"
                        + " attempts < 5");
        SETTLED.put(
                "E2b", "select id, handler_id from event_publication where processed_at is null");

        trigger("P7", "payment_order", "OLD.status = 'PAID' and NEW.status <> 'PAID'");
        trigger(
                "R5",
                "ai_routine_recommendation_job",
                "OLD.status in ('SUCCEEDED', 'FAILED') and (NEW.status <> OLD.status or"
                        + " not (NEW.recommendation_id <=> OLD.recommendation_id))");
        trigger("M4", "meal", "OLD.deleted_at is not null and NEW.deleted_at is null");
        trigger("M5", "meal", "NEW.client_revision < OLD.client_revision");
        trigger(
                "C4",
                "daily_goal",
                "OLD.is_achieved is not null and (not (NEW.is_achieved <=> OLD.is_achieved) or"
                        + " NEW.target_kcal <> OLD.target_kcal or not (NEW.intake_kcal <=> OLD.intake_kcal))");
        trigger(
                "C10",
                "weekly_workout_goal",
                "OLD.effective_week_start_date <= date(convert_tz(utc_timestamp(), '+00:00', '+09:00'))"
                        + " and NEW.target_count <> OLD.target_count");
        trigger("B8", "member", "OLD.status = 'DEACTIVATED' and NEW.status <> 'DEACTIVATED'");
        trigger("W7", "workout_record", "true");
        trigger("W7", "workout_record_set", "true");
        trigger("W7", "workout_session", "OLD.deleted_at is not null and NEW.deleted_at is null");
    }

    private static void trigger(String rule, String table, String broken) {
        TRIGGERS.add(
                "create trigger inv_%d after update on %s for each row begin if %s then insert into inv_violation (rule_id, detail) values ('%s', '%s'); end if; end"
                        .formatted(TRIGGERS.size(), table, broken, rule, table));
    }

    static List<String> brokenAlways(JdbcTemplate jdbc) {
        List<String> broken = new ArrayList<>();
        jdbc.query(
                "select distinct rule_id from inv_violation",
                row -> {
                    broken.add(row.getString(1));
                });
        ALWAYS.forEach((rule, sql) -> check(jdbc, broken, rule, sql));
        // 판정과 스트릭은 한 트랜잭션에서 저장한다. 나중 판정이 다시 세어 고치기 전에 본다
        streaksMatchHistory(jdbc, broken);
        return broken;
    }

    static List<String> brokenSettled(JdbcTemplate jdbc, Gateway gateway) {
        List<String> broken = new ArrayList<>(brokenAlways(jdbc));
        SETTLED.forEach((rule, sql) -> check(jdbc, broken, rule, sql));
        moneyIsAccounted(jdbc, gateway, broken);
        return broken;
    }

    private static void check(JdbcTemplate jdbc, List<String> broken, String rule, String sql) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql);
        if (!rows.isEmpty()) {
            broken.add(rule + " " + rows);
        }
    }

    /** P6. 결제사가 승인한 돈은 PAID가 되거나 불일치 기록으로 남는다. */
    private static void moneyIsAccounted(JdbcTemplate jdbc, Gateway gateway, List<String> broken) {
        for (Payment payment : gateway.approved().values()) {
            Integer found =
                    jdbc.queryForObject(
                            "select (select count(*) from payment_order where payment_key = ? and status ="
                                    + " 'PAID' and amount = ?) + (select count(*) from"
                                    + " payment_reconciliation_issue where transaction_key = ? and resolved_at"
                                    + " is null)",
                            Integer.class,
                            payment.paymentKey(),
                            payment.amount(),
                            payment.transactionKey());
            if (found == 0) {
                broken.add("P6 " + payment.orderNo());
            }
        }
    }

    /** G4. 업무 코드를 쓰지 않고 이력에서 스트릭을 다시 센다. */
    private static void streaksMatchHistory(JdbcTemplate jdbc, List<String> broken) {
        jdbc.queryForList("select * from growth_record")
                .forEach(
                        row -> {
                            Object member = row.get("member_id");
                            int[] diet =
                                    streak(
                                            jdbc,
                                            "select goal_date, is_achieved from growth_daily_judgment where"
                                                    + " member_id = ? order by goal_date",
                                            member,
                                            1);
                            int[] workout =
                                    streak(
                                            jdbc,
                                            "select week_start_date, is_achieved from growth_weekly_judgment"
                                                    + " where member_id = ? order by week_start_date",
                                            member,
                                            7);
                            String stored =
                                    row.get("diet_streak_days")
                                            + "/"
                                            + row.get("diet_longest_days")
                                            + "/"
                                            + row.get("workout_streak_weeks")
                                            + "/"
                                            + row.get("workout_longest_weeks");
                            String counted =
                                    diet[0] + "/" + diet[1] + "/" + workout[0] + "/" + workout[1];
                            if (!stored.equals(counted)) {
                                broken.add("G4 " + stored + " <> " + counted);
                            }
                        });
    }

    private static int[] streak(JdbcTemplate jdbc, String sql, Object member, int days) {
        int[] result = new int[2];
        LocalDate[] before = new LocalDate[1];
        jdbc.query(
                sql,
                row -> {
                    LocalDate on = row.getDate(1).toLocalDate();
                    if (!row.getBoolean(2)) {
                        result[0] = 0;
                        before[0] = null;
                        return;
                    }
                    result[0] = on.minusDays(days).equals(before[0]) ? result[0] + 1 : 1;
                    result[1] = Math.max(result[1], result[0]);
                    before[0] = on;
                },
                member);
        return result;
    }
}
