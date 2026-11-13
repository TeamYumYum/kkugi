package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent;
import com.ssafy.kkugi.domain.meal.application.DailyNutritionView;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 인증된 회원과 질문의 주제·기간에 해당하는 집계값만 AI에 전달한다. */
@Service
@RequiredArgsConstructor
public class PersonalChatContextService {
    private final CoachingToday today;
    private final MealQueryService meals;
    private final DailyGoalService goals;
    private final WeeklyReportQueryService reports;
    private final WeeklyWorkoutJudgmentService workouts;

    public Map<String, Object> summarize(long memberId, Route route) {
        if (route.clarify() || (!route.diet() && !route.workout())) return Map.of();
        LocalDate date = today.get();
        if (route.period().equals("lastWeek")) {
            LocalDate monday =
                    date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
            return previousReport(memberId, monday, route);
        }
        LocalDate start = route.period().equals("recent7") ? date.minusDays(6) : date;
        var context = period(start, date);
        if (route.diet()) addMeals(context, memberId, start, date);
        if (route.workout())
            context.put("workoutCount", workouts.countedInPeriod(memberId, start, date));
        return context;
    }

    private static Map<String, Object> period(LocalDate start, LocalDate end) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("startDate", start.toString());
        context.put("endDate", end.toString());
        return context;
    }

    private void addMeals(
            Map<String, Object> context, long memberId, LocalDate start, LocalDate end) {
        var days = meals.dailyNutritionTotals(memberId, start, end);
        int intake = days.stream().mapToInt(DailyNutritionView::kcal).sum();
        context.put("periodDays", days.size());
        context.put("loggedDays", days.stream().filter(day -> day.mealCount() > 0).count());
        context.put("mealCount", days.stream().mapToInt(DailyNutritionView::mealCount).sum());
        context.put("intakeKcal", intake);
        context.put(
                "carbG",
                days.stream()
                        .map(DailyNutritionView::carbohydrateG)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
        context.put(
                "proteinG",
                days.stream()
                        .map(DailyNutritionView::proteinG)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
        context.put(
                "fatG",
                days.stream()
                        .map(DailyNutritionView::fatG)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
        if (start.equals(end)) {
            var goal = goals.find(memberId, end);
            context.put("goalReady", goal.isPresent());
            goal.ifPresent(
                    value -> {
                        context.put("targetKcal", value.getTargetKcal());
                        context.put(
                                "remainingKcal",
                                value.getTargetKcal().subtract(BigDecimal.valueOf(intake)));
                    });
        }
    }

    private Map<String, Object> previousReport(long memberId, LocalDate monday, Route route) {
        WeeklyReportView report;
        try {
            report = reports.ofWeek(memberId, monday);
        } catch (BusinessException ex) {
            if (ex.getErrorCode() != ErrorCode.NOT_FOUND) throw ex;
            var missing = period(monday, monday.plusDays(6));
            missing.put("reportAvailable", false);
            return missing;
        }
        var context = period(report.periodStartDate(), report.periodEndDate());
        context.put("reportAvailable", true);
        WeeklyReportContent content = report.content();
        if (route.diet()) {
            var diet = content.diet();
            context.put("periodDays", diet.periodDays());
            context.put("loggedDays", diet.loggedDays());
            context.put("avgIntakeKcal", diet.avgIntakeKcal());
            context.put("avgTargetKcal", diet.avgTargetKcal());
            context.put("carbRate", content.nutrients().carbRate());
            context.put("proteinRate", content.nutrients().proteinRate());
            context.put("fatRate", content.nutrients().fatRate());
        }
        if (route.workout()) {
            context.put("workoutCount", content.workout().countedCount());
            context.put("workoutTarget", content.workout().targetCount());
        }
        context.values().removeIf(java.util.Objects::isNull);
        return context;
    }

    public record Route(boolean diet, boolean workout, String period, boolean clarify) {
        public Route {
            if (!java.util.Set.of("today", "recent7", "lastWeek").contains(period)) {
                throw new IllegalArgumentException("Unknown chat period");
            }
        }
    }
}
