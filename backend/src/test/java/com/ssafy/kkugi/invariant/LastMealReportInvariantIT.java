package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.domain.coaching.application.DailyGoalService;
import com.ssafy.kkugi.domain.coaching.application.LastMealRefreshWriter;
import com.ssafy.kkugi.domain.coaching.application.LastMealWriter;
import com.ssafy.kkugi.domain.coaching.application.PlanAdjustmentService;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportNotificationService;
import com.ssafy.kkugi.domain.coaching.model.LastMealBasis;
import com.ssafy.kkugi.domain.coaching.model.LastMealCombo;
import com.ssafy.kkugi.domain.coaching.model.LastMealItem;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendation;
import com.ssafy.kkugi.domain.coaching.model.LastMealRefreshResult;
import com.ssafy.kkugi.domain.coaching.model.MacroRatio;
import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class LastMealReportInvariantIT extends World {
    @Autowired LastMealWriter writer;
    @Autowired LastMealRefreshWriter refreshes;
    @Autowired DailyGoalService dailyGoals;
    @Autowired CoachingPlanService plans;
    @Autowired PlanAdjustmentService adjustments;
    @Autowired WeeklyReportNotificationService reports;
    @Autowired MemberWithdrawer withdrawer;

    private long food;

    private void seed() {
        onboarded(A);
        dailyGoals.find(A, today());
        food = jdbc.queryForObject("select min(id) from food where is_active", Long.class);
        // 남은 열량이 1,000kcal 아래라야 다시 추천할 수 있다
        jdbc.update(
                "insert into meal (id, client_uuid, member_id, eaten_at, meal_type, version, created_at,"
                        + " updated_at) values (1, uuid(), ?, ?, 'LUNCH', 0, now(6), now(6))",
                A,
                today().atTime(0, 1));
        jdbc.update(
                "insert into meal_item (meal_id, item_order, food_name, grams, kcal_per_100g,"
                        + " carbohydrate_g_per_100g, protein_g_per_100g, fat_g_per_100g) values (1, 0, '밥',"
                        + " 100, 900, 100, 10, 10)");
        jdbc.update(
                "insert into event_publication (event_type, handler_id, payload, attempts, processed_at)"
                        + " values ('com.ssafy.kkugi.domain.meal.event.MealRecorded', 'x',"
                        + " json_object('memberId', ?, 'mealId', 1), 1, now(6))",
                A);
    }

    private LastMealBasis basis() {
        return new LastMealBasis(
                new BigDecimal("1500"),
                new MacroRatio(new BigDecimal("50"), new BigDecimal("30"), new BigDecimal("20")),
                900,
                new BigDecimal("100"),
                new BigDecimal("10"),
                new BigDecimal("10"));
    }

    private LastMealCombo combo(String name) {
        return new LastMealCombo(
                List.of(
                        new LastMealItem(
                                food,
                                name,
                                200,
                                new BigDecimal("150"),
                                new BigDecimal("20"),
                                new BigDecimal("10"),
                                new BigDecimal("3"),
                                "이유")),
                false,
                Map.of());
    }

    private Action create(String name) {
        return act(
                "추천 " + name,
                () ->
                        writer.create(
                                LastMealRecommendation.recommendedCombo(
                                        A, today(), basis(), combo(name))));
    }

    private Action finish(LastMealRefreshWriter.Request request, String name) {
        return act(
                "다시 추천 저장 " + name,
                () ->
                        refreshes.finishCombo(
                                request, LastMealRefreshResult.SUGGESTED, basis(), combo(name)));
    }

    /** 요청하고 바로 저장까지 한다. */
    private Action refresh(String name) {
        return act(
                "다시 추천 " + name,
                () -> {
                    var accepted = refreshes.request(A, today());
                    refreshes.finishCombo(
                            accepted.request(),
                            LastMealRefreshResult.SUGGESTED,
                            basis(),
                            combo(name));
                });
    }

    private Action withdraw() {
        return act("탈퇴", () -> withdrawer.withdraw(A));
    }

    @Test
    void createTwice() {
        seed();
        explore("끼니 추천 저장 × 같은 회원의 추천 저장", create("하나"), create("둘"));
        explore("끼니 추천 저장 × 직접 수정", create("하나"), act("직접 수정", () -> plans.changeTarget(A, 1500)));
        explore("끼니 추천 저장 × 주간 재조정", create("하나"), act("주간", () -> adjustments.adjustWeekly(A)));
        explore("끼니 추천 저장 × 탈퇴", create("하나"), withdraw());
    }

    @Test
    void refreshTwice() throws Exception {
        seed();
        create("하나").body().call();
        explore("다시 추천 × 다시 추천", refresh("둘"), refresh("셋"));
        var request = refreshes.request(A, today()).request();
        explore("다시 추천 저장 × 같은 요청의 저장", finish(request, "둘"), finish(request, "셋"));
        explore("다시 추천 저장 × 새 다시 추천", finish(request, "둘"), refresh("셋"));
        explore("다시 추천 저장 × 탈퇴", finish(request, "둘"), withdraw());
    }

    @Test
    void lastRefresh() throws Exception {
        seed();
        create("하나").body().call();
        refresh("둘").body().call();
        explore("마지막 다시 추천 × 다시 추천", refresh("셋"), refresh("넷"));
        explore(
                "다시 추천 × 관리자 재실행의 삭제",
                refresh("셋"),
                act("삭제", () -> writer.deleteForRerun(A, today())));
    }

    @Test
    void retries() {
        seed();
        LocalDateTime past = LocalDateTime.now(SEOUL).minusMinutes(20);
        writer.create(LastMealRecommendation.firstAttemptFailed(A, today(), basis(), past));
        Action retry =
                act(
                        "재시도",
                        () ->
                                writer.prepareRetry(A, today())
                                        .ifPresent(r -> writer.finishRetryCombo(r, combo("하나"))));
        explore("끼니 추천 재시도 × 재시도", retry, retry);
        explore("끼니 추천 재시도 × 포기", retry, act("포기", () -> writer.abandonRetry(A, today())));
    }

    @Test
    void reportNotices() {
        seed();
        var lastWeek = monday().minusWeeks(1);
        jdbc.update(
                "insert into weekly_report (member_id, week_start_date, period_start_date, content) values"
                        + " (?, ?, ?, '{}')",
                A,
                lastWeek,
                lastWeek);
        Action batch = act("정기 알림", () -> reports.notifyLastWeek());
        Action now = act("바로 알림", () -> reports.notifyNow(A, lastWeek));
        explore("리포트 정기 알림 × 정기 알림", batch, batch);
        explore("리포트 정기 알림 × 바로 알림", batch, now);
        explore("리포트 바로 알림 × 탈퇴", now, withdraw());
    }
}
