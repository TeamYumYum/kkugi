package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * 한 주의 인정 운동 횟수(REQ-COACH-16, 정책 1장 4·6·8, S15P31E101-259 D3). 운동 하나는 다음을 모두 만족하면 인정한다.
 *
 * <ul>
 *   <li>전체 세트가 1 이상이고 {@code 완료 × 5 ≥ 전체 × 2}다(40%, 반올림 없음).
 *   <li>그 주가 끝나기 전(다음 월요일 00:00 미만)에 서버에 처음 저장했다.
 * </ul>
 *
 * 종료 날짜(한국 시간)마다 최대 2회를 더하고, 같은 운동은 한 번만 센다.
 */
public final class WeeklyWorkoutCount {

    static final int MAX_PER_DAY = 2;

    private WeeklyWorkoutCount() {}

    /**
     * 판정에 쓰는 운동 한 건.
     *
     * @param endedAt 종료 시각(한국 시간)
     * @param firstSavedAt 서버에 처음 저장한 시각(한국 시간)
     */
    public record Workout(
            long sessionId,
            LocalDateTime endedAt,
            LocalDateTime firstSavedAt,
            int totalSets,
            int completedSets) {

        boolean countsBefore(LocalDateTime weekEnd) {
            return totalSets > 0
                    && (long) completedSets * 5 >= (long) totalSets * 2
                    && firstSavedAt.isBefore(weekEnd);
        }
    }

    /**
     * @param workouts 그 주에 끝난 운동
     * @param weekStart 그 주의 월요일(한국 시간)
     */
    public static int count(List<Workout> workouts, LocalDate weekStart) {
        return countedPerDay(workouts, weekStart).values().stream()
                .mapToInt(n -> Math.min(n, MAX_PER_DAY))
                .sum();
    }

    /** 같은 인정 규칙의 날짜순 누계가 목표에 처음 도달한 운동 종료 날짜. 판정 처리 날짜는 쓰지 않는다. */
    public static Optional<LocalDate> achievedOn(
            List<Workout> workouts, LocalDate weekStart, int targetCount) {
        if (targetCount < 1) {
            throw new IllegalArgumentException("주간 목표 횟수는 양수여야 한다");
        }
        int counted = 0;
        for (var day : countedPerDay(workouts, weekStart).entrySet()) {
            counted += Math.min(day.getValue(), MAX_PER_DAY);
            if (counted >= targetCount) {
                return Optional.of(day.getKey());
            }
        }
        return Optional.empty();
    }

    private static Map<LocalDate, Integer> countedPerDay(
            List<Workout> workouts, LocalDate weekStart) {
        LocalDateTime weekEnd = weekStart.plusWeeks(1).atStartOfDay();
        Set<Long> seen = new HashSet<>();
        Map<LocalDate, Integer> perDay = new TreeMap<>();
        for (Workout workout : workouts) {
            if (workout.countsBefore(weekEnd) && seen.add(workout.sessionId())) {
                perDay.merge(workout.endedAt().toLocalDate(), 1, Integer::sum);
            }
        }
        return perDay;
    }
}
