package com.ssafy.kkugi.streak;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * 스트릭의 참조 모델. 요구사항만 보고 서버와 다른 방법으로 답을 계산한다. 회원이 남긴 원본 기록만 들고 있다가, 물을 때마다 처음부터 다시 센다. 판정이나 스트릭을 저장하지
 * 않는다.
 *
 * <p>서버 코드를 부르지 않는다. 같은 코드를 쓰면 서버가 틀렸을 때 함께 틀리기 때문이다. 근거는 메서드마다 적은 요구사항 번호다.
 */
final class StreakModel {

    /** 지운 식사도 남겨 둔다. 늦게 온 저장이 되살리지 않는지 보기 위해서다. */
    private static final class Meal {
        LocalDateTime eatenAt;
        int kcal;
        int revision;
        boolean deleted;
    }

    private record Workout(LocalDateTime endedAt, LocalDateTime savedAt, int sets, int done) {}

    /** 지금 스트릭과 가장 길었던 스트릭. */
    record Streak(int current, int longest) {}

    private final int targetKcal;
    private final LocalDate startedOn;
    private final Map<String, Meal> meals = new HashMap<>();
    private final Map<String, Workout> workouts = new HashMap<>();

    /** 그 주부터 쓰는 주간 목표. */
    private final TreeMap<LocalDate, Integer> weeklyGoals = new TreeMap<>();

    StreakModel(int targetKcal, LocalDate startedOn) {
        this.targetKcal = targetKcal;
        this.startedOn = startedOn;
    }

    /** 오늘 0시부터 지금까지 먹은 식사만 저장하고, 지난 날짜의 식사는 바꾸지 않는다(REQ-MEAL-07, REQ-MEAL-09). */
    void saveMeal(String id, int revision, LocalDateTime eatenAt, int kcal, LocalDateTime now) {
        Meal meal = meals.get(id);
        if (!eatenAt.toLocalDate().equals(now.toLocalDate()) || eatenAt.isAfter(now)) {
            return;
        }
        if (meal != null
                && (meal.deleted
                        || revision <= meal.revision
                        || !meal.eatenAt.toLocalDate().equals(now.toLocalDate()))) {
            return;
        }
        Meal saved = meal == null ? new Meal() : meal;
        saved.eatenAt = eatenAt;
        saved.kcal = kcal;
        saved.revision = revision;
        meals.put(id, saved);
    }

    void deleteMeal(String id, LocalDateTime now) {
        Meal meal = meals.get(id);
        if (meal != null && meal.eatenAt.toLocalDate().equals(now.toLocalDate())) {
            meal.deleted = true;
        }
    }

    /** 같은 운동은 처음 저장한 내용으로 한 번만 남는다(REQ-WORKOUT-21, REQ-WORKOUT-30). */
    void saveWorkout(String id, LocalDateTime endedAt, int sets, int done, LocalDateTime now) {
        workouts.putIfAbsent(id, new Workout(endedAt, now, sets, done));
    }

    /** 처음 정한 주는 1회, 고른 횟수는 다음 주부터다. 다시 바꾸면 다음 주 값만 바뀐다(REQ-COACH-16). */
    void setWeeklyGoal(int count, LocalDateTime now) {
        LocalDate week = monday(now.toLocalDate());
        if (weeklyGoals.isEmpty()) {
            weeklyGoals.put(week, 1);
        }
        weeklyGoals.put(week.plusWeeks(1), count);
    }

    /** 하루 합계는 지우지 않은 식사의 합이다(REQ-MEAL-08). */
    int intake(LocalDate day) {
        return meals.values().stream()
                .filter(m -> !m.deleted && m.eatenAt.toLocalDate().equals(day))
                .mapToInt(m -> m.kcal)
                .sum();
    }

    /** 목표의 90% 이상 110% 이하를 먹은 날이 달성이다(REQ-COACH-11, Q-COACH-10). */
    boolean dayAchieved(LocalDate day) {
        int tenTimes = intake(day) * 10;
        return tenTimes >= targetKcal * 9 && tenTimes <= targetKcal * 11;
    }

    /** 세트의 40% 이상을 끝내고 그 주가 끝나기 전에 저장한 운동을 하루 2회까지 센다(REQ-COACH-16). */
    int countedWorkouts(LocalDate week) {
        int counted = 0;
        for (LocalDate day = week; day.isBefore(week.plusWeeks(1)); day = day.plusDays(1)) {
            LocalDate on = day;
            Collection<Workout> all = workouts.values();
            long good =
                    all.stream()
                            .filter(w -> w.endedAt.toLocalDate().equals(on))
                            .filter(w -> w.savedAt.isBefore(week.plusWeeks(1).atStartOfDay()))
                            .filter(w -> w.done * 10 >= w.sets * 4)
                            .count();
            counted += (int) Math.min(good, 2);
        }
        return counted;
    }

    /** 그 주의 달성 여부. 목표를 정하기 전의 주는 {@code null}이다. */
    Boolean weekAchieved(LocalDate week) {
        var goal = weeklyGoals.floorEntry(week);
        return goal == null ? null : countedWorkouts(week) >= goal.getValue();
    }

    /** 어제까지 이어서 달성한 날의 수(REQ-GROWTH-06, REQ-GROWTH-07). 오늘은 아직 끝나지 않아 세지 않는다. */
    Streak diet(LocalDate today) {
        return count(startedOn, today.minusDays(1), 1, this::dayAchieved);
    }

    /** 이어서 달성한 주의 수. 이번 주는 달성했을 때만 센다(REQ-GROWTH-13). */
    Streak workout(LocalDate today) {
        LocalDate week = monday(today);
        LocalDate first = weeklyGoals.isEmpty() ? week : weeklyGoals.firstKey();
        boolean now = Boolean.TRUE.equals(weekAchieved(week));
        return count(first, now ? week : week.minusWeeks(1), 7, this::weekAchieved);
    }

    private static Streak count(
            LocalDate from, LocalDate to, int step, Function<LocalDate, Boolean> achieved) {
        int run = 0;
        int longest = 0;
        for (LocalDate on = from; !on.isAfter(to); on = on.plusDays(step)) {
            run = Boolean.TRUE.equals(achieved.apply(on)) ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        return new Streak(run, longest);
    }

    static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
