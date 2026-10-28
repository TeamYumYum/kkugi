package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주간 운동 목표(REQ-COACH-16, S15P31E101-258). 회원이 고른 횟수를 저장하고 이번 주·다음 주에 적용되는 목표를 돌려준다. 처음 정한 주는 1회,
 * 변경은 다음 주부터다(정책 1장 2·3). 목표를 정하지 않은 회원에게 기본값을 만들지 않는다(정책 1장 1, 2장).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeeklyWorkoutGoalService {

    private final WeeklyWorkoutGoalWriter writer;
    private final WeeklyWorkoutGoalRepository repository;
    private final CoachingToday today;

    /** 판정 서비스가 이 서비스의 {@link #targetFor}를 읽으므로, 서로 생성자로 물면 빈 순환이 된다. 처음 설정 뒤에만 꺼내 쓴다. */
    private final ObjectProvider<WeeklyWorkoutJudgmentService> judgmentService;

    /**
     * 목표를 정하거나 바꾼다. 트랜잭션은 {@link WeeklyWorkoutGoalWriter}에만 있다. 첫 설정 경합으로 유일 제약에 걸리면 같은 주로 한 번 다시
     * 쓴다. 바깥 트랜잭션 안에서 부르면 다시 쓰기가 같은 트랜잭션에 묶여 실패하므로 트랜잭션 밖에서만 부른다.
     *
     * <p>처음 설정이면 저장이 커밋된 뒤 이번 주를 즉시 판정한다(S15P31E101-259 D5, 플랜 리뷰 F3). 목표를 정하기 전에 이번 주에 한 운동도 첫 주에
     * 세므로(정책 1장 3), 운동을 더 올리지 않아도 바로 달성할 수 있다. 판정이 실패해도 설정 결과는 그대로 돌려주고 로그만 남긴다. 그 주는 주 마감이 다시 센다.
     */
    public WeeklyWorkoutGoalView set(long memberId, Integer targetCount) {
        WeeklyWorkoutGoalCount count = WeeklyWorkoutGoalCount.of(targetCount);
        LocalDate thisWeek = today.weekStart();
        boolean first;
        try {
            first = writer.apply(memberId, thisWeek, count);
        } catch (DataIntegrityViolationException e) {
            log.info("주간 운동 목표 첫 설정 경합으로 다시 쓴다. memberId={}", memberId, e);
            first = writer.apply(memberId, thisWeek, count);
        }
        if (first) {
            judgeFirstWeek(memberId, thisWeek);
        }
        return view(memberId, thisWeek);
    }

    private void judgeFirstWeek(long memberId, LocalDate thisWeek) {
        try {
            judgmentService.getObject().judgeIfAchieved(memberId, thisWeek);
        } catch (RuntimeException e) {
            log.error(
                    "첫 목표 설정 뒤 주간 운동 판정에 실패했다. 주 마감 때 다시 센다. memberId={}, weekStart={}",
                    memberId,
                    thisWeek,
                    e);
        }
    }

    /** 이번 주·다음 주 목표. 정한 적이 없으면 {@link WeeklyWorkoutGoalView#NOT_CONFIGURED}. */
    @Transactional(readOnly = true)
    public WeeklyWorkoutGoalView get(long memberId) {
        return view(memberId, today.weekStart());
    }

    /** 그 주에 적용되는 목표. 처음 정한 주보다 이른 주면 비어 있다. 259 판정이 주마다 읽는다. */
    @Transactional(readOnly = true)
    public Optional<WeeklyWorkoutTarget> targetFor(long memberId, LocalDate weekStart) {
        return repository
                .findFirstByMemberIdAndEffectiveWeekStartDateLessThanEqualOrderByEffectiveWeekStartDateDesc(
                        memberId, weekStart)
                .map(goal -> toTarget(goal, weekStart));
    }

    private WeeklyWorkoutGoalView view(long memberId, LocalDate thisWeek) {
        Optional<WeeklyWorkoutTarget> current = targetFor(memberId, thisWeek);
        Optional<WeeklyWorkoutTarget> next = targetFor(memberId, thisWeek.plusWeeks(1));
        if (current.isEmpty() || next.isEmpty()) {
            return WeeklyWorkoutGoalView.NOT_CONFIGURED;
        }
        return new WeeklyWorkoutGoalView(
                true,
                current.get(),
                next.get(),
                progress(memberId, thisWeek, current.get().targetCount()));
    }

    /**
     * 이번 주 진행(S15P31E101-279). 운동 기록 조회가 실패하면 진행만 비우고 목표는 그대로 돌려준다. 목표 설정은 이미 저장되었고, 진행은 다음 조회 때 다시
     * 센다(리뷰 R1 F1·R2 F1). 달성 기준은 판정과 같은 {@link WeeklyWorkoutJudgment#achieves}다.
     */
    private WeeklyWorkoutProgress progress(long memberId, LocalDate thisWeek, int targetCount) {
        try {
            int counted = judgmentService.getObject().countedWorkouts(memberId, thisWeek);
            return new WeeklyWorkoutProgress(
                    counted, WeeklyWorkoutJudgment.achieves(counted, targetCount));
        } catch (RuntimeException e) {
            log.error(
                    "이번 주 운동 진행을 세지 못했다. 목표만 돌려준다. memberId={}, weekStart={}",
                    memberId,
                    thisWeek,
                    e);
            return null;
        }
    }

    /** 첫 주 표시는 그 행이 시작한 주에만 붙는다. 첫 주 행이 다음 주까지 이어져도 그 주는 첫 주가 아니다. */
    private static WeeklyWorkoutTarget toTarget(WeeklyWorkoutGoal goal, LocalDate weekStart) {
        boolean firstWeek =
                goal.isFirstWeek() && goal.getEffectiveWeekStartDate().equals(weekStart);
        return new WeeklyWorkoutTarget(weekStart, goal.getTargetCount().getValue(), firstWeek);
    }
}
