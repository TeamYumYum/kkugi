package com.ssafy.kkugi.domain.coaching.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.coaching.application.PersonalChatContextService.Route;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent;
import com.ssafy.kkugi.domain.meal.application.*;
import com.ssafy.kkugi.global.error.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;

class PersonalChatContextServiceTest {
    final CoachingToday clock = mock(CoachingToday.class);
    final MealQueryService meals = mock(MealQueryService.class);
    final DailyGoalService goals = mock(DailyGoalService.class);
    final WeeklyWorkoutJudgmentService workouts = mock(WeeklyWorkoutJudgmentService.class);
    final WeeklyReportQueryService reports = mock(WeeklyReportQueryService.class);
    final PersonalChatContextService service =
            new PersonalChatContextService(clock, meals, goals, reports, workouts);
    final LocalDate monday = LocalDate.of(2026, 11, 9);

    @Test
    void generalAndClarifyDoNotLookUpAnything() {
        assertTrue(service.summarize(1, new Route(false, false, "today", false)).isEmpty());
        assertTrue(service.summarize(2, new Route(true, true, "recent7", true)).isEmpty());
        verifyNoInteractions(clock, meals, goals, workouts, reports);
    }

    DailyNutritionView day(int count, int kcal) {
        return new DailyNutritionView(
                monday, count, kcal, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    @Test
    void dietSeparatesRecordedIntakeMissingGoalAndNoLogs() {
        when(clock.get()).thenReturn(monday);
        when(meals.dailyNutritionTotals(1, monday, monday))
                .thenReturn(List.of(day(2, 1550)))
                .thenReturn(List.of(day(3, 2120)));
        when(meals.dailyNutritionTotals(2, monday, monday)).thenReturn(List.of(day(0, 0)));
        var goal = mock(DailyGoal.class);
        when(goal.getTargetKcal()).thenReturn(BigDecimal.valueOf(2000));
        when(goals.find(1, monday)).thenReturn(Optional.of(goal));
        var route = new Route(true, false, "today", false);
        assertEquals(BigDecimal.valueOf(450), service.summarize(1, route).get("remainingKcal"));
        assertEquals(BigDecimal.valueOf(-120), service.summarize(1, route).get("remainingKcal"));
        var missing = service.summarize(2, route);
        assertEquals(0L, missing.get("loggedDays"));
        assertEquals(false, missing.get("goalReady"));
        assertFalse(missing.containsKey("remainingKcal"));
        assertFalse(missing.containsKey("workoutCount"));
        verifyNoInteractions(workouts, reports);
    }

    @Test
    void recentPeriodSelectsOnlyRequestedData() {
        when(clock.get()).thenReturn(monday);
        var start = monday.minusDays(6);
        when(workouts.countedInPeriod(3, start, monday)).thenReturn(2);
        var context = service.summarize(3, new Route(false, true, "recent7", false));
        assertEquals(
                Map.of(
                        "startDate",
                        start.toString(),
                        "endDate",
                        monday.toString(),
                        "workoutCount",
                        2),
                context);
        verifyNoInteractions(meals, goals, reports);
    }

    @Test
    void mondayUsesPreviousSnapshotAndItsActualOnboardingPeriod() {
        when(clock.get()).thenReturn(monday);
        var previous = monday.minusWeeks(1);
        var periodStart = previous.plusDays(4);
        var content =
                new WeeklyReportContent(
                        1,
                        new WeeklyReportContent.Diet(3, 2, 1, 1500, 2000, null),
                        new WeeklyReportContent.Nutrients(null, null, null, null),
                        new WeeklyReportContent.Workout(1, 3, null),
                        null,
                        null);
        when(reports.ofWeek(4, previous))
                .thenReturn(
                        new WeeklyReportView(previous, periodStart, monday.minusDays(1), content));
        when(reports.ofWeek(5, previous)).thenThrow(new BusinessException(ErrorCode.NOT_FOUND));
        var route = new Route(true, true, "lastWeek", false);
        assertEquals(
                Map.of(
                        "startDate",
                        periodStart.toString(),
                        "endDate",
                        monday.minusDays(1).toString(),
                        "reportAvailable",
                        true,
                        "periodDays",
                        3,
                        "loggedDays",
                        2,
                        "avgIntakeKcal",
                        1500,
                        "avgTargetKcal",
                        2000,
                        "workoutCount",
                        1,
                        "workoutTarget",
                        3),
                service.summarize(4, route));
        assertEquals(
                Map.of(
                        "startDate",
                        previous.toString(),
                        "endDate",
                        monday.minusDays(1).toString(),
                        "reportAvailable",
                        false),
                service.summarize(5, route));
        verifyNoInteractions(meals, goals, workouts);
    }
}
