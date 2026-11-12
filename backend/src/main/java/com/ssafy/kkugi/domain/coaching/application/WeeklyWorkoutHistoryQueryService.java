package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 목표 판정은 그대로 읽고, 정확한 원천이 있는 달성 주의 운동 날짜만 같은 인정 규칙으로 구한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WeeklyWorkoutHistoryQueryService {

    private final WeeklyWorkoutJudgmentRepository judgments;
    private final WorkoutRecordQueryService workouts;
    private final CoachingToday today;

    public WeeklyWorkoutHistory get(long memberId) {
        LocalDate to = today.get();
        LocalDate from = to.minusDays(30);
        LocalDate firstWeek = monday(from);
        LocalDate lastWeek = monday(to);
        Map<LocalDate, WeeklyWorkoutJudgment> byWeek =
                judgments
                        .findAllByMemberIdAndWeekStartDateBetweenOrderByWeekStartDateAsc(
                                memberId, firstWeek, lastWeek)
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        WeeklyWorkoutJudgment::getWeekStartDate,
                                        Function.identity()));
        var weeks = new ArrayList<WeeklyWorkoutHistory.Week>();
        for (LocalDate week = firstWeek; !week.isAfter(lastWeek); week = week.plusWeeks(1)) {
            WeeklyWorkoutJudgment judgment = byWeek.get(week);
            weeks.add(
                    new WeeklyWorkoutHistory.Week(
                            week,
                            judgment == null ? null : judgment.isAchieved(),
                            judgment != null && judgment.isAchieved()
                                    ? achievedOn(memberId, judgment)
                                    : null,
                            judgment == null ? null : judgment.getTargetCount()));
        }
        return new WeeklyWorkoutHistory(from, to, weeks);
    }

    private LocalDate achievedOn(long memberId, WeeklyWorkoutJudgment judgment) {
        LocalDate week = judgment.getWeekStartDate();
        var activities =
                workouts.weeklyActivities(memberId, week).stream()
                        .map(
                                a ->
                                        new WeeklyWorkoutCount.Workout(
                                                a.sessionId(),
                                                a.endedAt(),
                                                a.firstSavedAt(),
                                                a.totalSets(),
                                                a.completedSets()))
                        .toList();
        return WeeklyWorkoutCount.achievedOn(activities, week, judgment.getTargetCount())
                .orElse(null);
    }

    private static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
