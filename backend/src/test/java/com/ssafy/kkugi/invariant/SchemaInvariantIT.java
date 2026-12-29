package com.ssafy.kkugi.invariant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** DB 제약이 지키는 불변식. 제약은 실행 순서와 관계없이 막으므로 마이그레이션을 끝낸 스키마에 제약이 있는지만 본다. */
class SchemaInvariantIT extends World {

    @Test
    void constraintsExist() {
        Map<String, String> constraints =
                Map.ofEntries(
                        Map.entry("P1", "uk_payment_order_member_id_client_request_id"),
                        Map.entry("P10", "ck_ai_routine_pass_balance"),
                        Map.entry("R1", "uk_ai_routine_recommendation_job_active_member_id"),
                        Map.entry(
                                "R2",
                                "uk_ai_routine_recommendation_job_member_id_client_request_id"),
                        Map.entry("W1", "uk_workout_session_client_uuid"),
                        Map.entry("M1", "uk_meal_client_uuid"),
                        Map.entry("M2", "uk_meal_photo_recognition_id"),
                        Map.entry("M11", "uk_food_source_id"),
                        Map.entry("C1", "uk_program_open_member_id"),
                        Map.entry("C3", "uk_daily_goal_member_id_goal_date"),
                        Map.entry("C7", "uk_plan_adjustment_member_id_week_start_date"),
                        Map.entry(
                                "C8", "uk_weekly_workout_goal_member_id_effective_week_start_date"),
                        Map.entry("C11", "uk_weekly_workout_judgment_member_id_week_start_date"),
                        Map.entry("C13", "uk_weight_record_member_id_recorded_on"),
                        Map.entry("C14", "uk_weekly_report_member_id_week_start_date"),
                        Map.entry(
                                "C16", "uk_last_meal_recommendation_member_id_recommendation_date"),
                        Map.entry("G1", "uk_growth_record_member_id"),
                        Map.entry("G2", "uk_growth_daily_judgment_member_id_goal_date"),
                        Map.entry("G3", "uk_growth_weekly_judgment_member_id_week_start_date"),
                        Map.entry("G6", "uk_member_badge_member_id_badge_id"),
                        Map.entry("B1", "uk_social_account_provider_provider_user_id"),
                        Map.entry("B4", "uk_member_device_install_id"),
                        Map.entry("B5", "uk_member_device_fcm_token"),
                        Map.entry("B6", "uk_member_notification_member_id_notification_key"),
                        Map.entry("A1", "uk_correction_review_photo_recognition_id"),
                        Map.entry("A2", "ck_correction_review_reject_reason"));

        assertThat(
                        jdbc.queryForList(
                                "select constraint_name from information_schema.table_constraints where"
                                        + " table_schema = database() and constraint_type in ('UNIQUE',"
                                        + " 'CHECK') and enforced = 'YES'",
                                String.class))
                .containsAll(constraints.values());
    }
}
