package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 주간 운동 목표 판정(REQ-COACH-16, 정책 1장 7·8, S15P31E101-259 D5·D6·D7).
 *
 * <ul>
 *   <li>즉시 판정: 운동을 저장했을 때와 목표를 처음 정했을 때 그 주를 본다. 인정 횟수가 목표 이상이면 달성으로 판정한다. 아직 모자라면 아무것도 쓰지 않는다. 진행
 *       중인 주는 미달성으로 확정하지 않기 때문이다(W10).
 *   <li>주 마감: 판정하지 않은 지난 주 중 최근 {@value #LOOK_BACK_WEEKS}주를, 그 주에 목표가 있던 회원마다 달성 또는 미달성으로 판정한다. 서버가
 *       그보다 오래 꺼져 있었던 주는 판정하지 않는다(알려진 한계).
 * </ul>
 *
 * <p>목표가 없는 주와 이미 판정한 주는 건너뛴다. 한 회원·주는 한 번만 판정하고 뒤집지 않는다.
 *
 * <p>트랜잭션을 두지 않는다. 저장은 {@link WeeklyWorkoutJudgeWriter}의 새 트랜잭션에서 한다. 같은 주가 동시에 판정되어 유일 키에 걸리면, 여기서
 * 그 주의 행이 실제로 있는지 다시 읽어 판단한다. 바깥 트랜잭션이 있으면 그 다시 읽기가 상대의 커밋을 보지 못할 수 있다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeeklyWorkoutJudgmentService {

    /** 주 마감이 거슬러 보는 주 수. 지난주부터 4주 전까지다. */
    static final int LOOK_BACK_WEEKS = 4;

    private final WeeklyWorkoutGoalService goalService;
    private final WeeklyWorkoutGoalRepository goalRepository;
    private final WeeklyWorkoutJudgmentRepository judgmentRepository;
    private final WorkoutRecordQueryService workoutQueryService;
    private final WeeklyWorkoutJudgeWriter writer;
    private final CoachingToday today;

    /** 운동 저장 뒤 즉시 판정. 판정할 주는 종료 시각(한국 시간)의 날짜가 속한 주다(정책 1장 5). */
    public void judgeAfterWorkout(long memberId, LocalDateTime endedAt) {
        judgeIfAchieved(
                memberId,
                endedAt.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
    }

    /** 그 주를 즉시 판정한다. 달성했을 때만 판정 행을 만든다. */
    public void judgeIfAchieved(long memberId, LocalDate weekStart) {
        judge(memberId, weekStart, false);
    }

    /** 주 마감. 이번 주 전까지, 판정하지 않은 최근 {@value #LOOK_BACK_WEEKS}주를 판정한다. 회원·주 하나가 실패해도 나머지는 계속한다. */
    public void closeUnjudgedWeeks() {
        LocalDate thisWeek = today.weekStart();
        for (int back = LOOK_BACK_WEEKS; back >= 1; back--) {
            LocalDate week = thisWeek.minusWeeks(back);
            // ponytail: 회원·주마다 존재 확인을 한 번씩 한다. 회원이 많아지면 판정 안 된 회원만 고르는 쿼리로 바꾼다
            for (Long memberId : goalRepository.findMemberIdsWithGoalOn(week)) {
                try {
                    judge(memberId, week, true);
                } catch (RuntimeException e) {
                    log.error(
                            "주간 운동 마감 판정에 실패했다. 다음 실행 때 다시 시도한다. memberId={}, weekStart={}",
                            memberId,
                            week,
                            e);
                }
            }
        }
    }

    /**
     * 그 주의 인정 운동 횟수(정책 1장 4~8). 판정과 화면 조회(S15P31E101-279)가 같은 계산을 쓴다. 저장해 둔 값이 아니라 지금 운동 기록으로 센다.
     * 운동 기록은 고치거나 지울 수 없으므로 판정 뒤에 다시 세어도 판정 때보다 줄지 않는다.
     */
    public int countedWorkouts(long memberId, LocalDate weekStart) {
        return countedInWeek(memberId, weekStart, weekStart, weekStart.plusDays(6));
    }

    /** 기간 경계에 걸친 주마다 같은 인정 규칙을 적용한다. */
    public int countedInPeriod(long memberId, LocalDate start, LocalDate end) {
        LocalDate firstWeek = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        int count = 0;
        for (LocalDate week = firstWeek; !week.isAfter(end); week = week.plusWeeks(1)) {
            count += countedInWeek(memberId, week, start, end);
        }
        return count;
    }

    private int countedInWeek(long memberId, LocalDate weekStart, LocalDate start, LocalDate end) {
        List<WeeklyWorkoutCount.Workout> workouts =
                workoutQueryService.weeklyActivities(memberId, weekStart).stream()
                        .filter(
                                a ->
                                        !a.endedAt().toLocalDate().isBefore(start)
                                                && !a.endedAt().toLocalDate().isAfter(end))
                        .map(
                                a ->
                                        new WeeklyWorkoutCount.Workout(
                                                a.sessionId(),
                                                a.endedAt(),
                                                a.firstSavedAt(),
                                                a.totalSets(),
                                                a.completedSets()))
                        .toList();
        return WeeklyWorkoutCount.count(workouts, weekStart);
    }

    private void judge(long memberId, LocalDate weekStart, boolean closing) {
        if (judgmentRepository.existsByMemberIdAndWeekStartDate(memberId, weekStart)) {
            return;
        }
        Optional<WeeklyWorkoutTarget> target = goalService.targetFor(memberId, weekStart);
        if (target.isEmpty()) {
            return;
        }
        int counted = countedWorkouts(memberId, weekStart);
        int targetCount = target.get().targetCount();
        if (!closing && !WeeklyWorkoutJudgment.achieves(counted, targetCount)) {
            return;
        }
        WeeklyWorkoutJudgment judgment =
                WeeklyWorkoutJudgment.of(
                        memberId, weekStart, counted, targetCount, today.now().toLocalDateTime());
        try {
            writer.write(judgment);
        } catch (DataIntegrityViolationException e) {
            // 다른 무결성 오류까지 삼키지 않도록, 그 주의 행이 실제로 있을 때만 이미 판정된 것으로 본다
            if (!judgmentRepository.existsByMemberIdAndWeekStartDate(memberId, weekStart)) {
                throw e;
            }
            log.info("같은 주가 이미 판정되었다. memberId={}, weekStart={}", memberId, weekStart);
        }
    }
}
