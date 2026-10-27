package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

    /**
     * 목표를 정하거나 바꾼다. 트랜잭션은 {@link WeeklyWorkoutGoalWriter}에만 있다. 첫 설정 경합으로 유일 제약에 걸리면 같은 주로 한 번 다시
     * 쓴다. 바깥 트랜잭션 안에서 부르면 다시 쓰기가 같은 트랜잭션에 묶여 실패하므로 트랜잭션 밖에서만 부른다.
     */
    public WeeklyWorkoutGoalView set(long memberId, Integer targetCount) {
        WeeklyWorkoutGoalCount count = WeeklyWorkoutGoalCount.of(targetCount);
        LocalDate thisWeek = today.weekStart();
        try {
            writer.apply(memberId, thisWeek, count);
        } catch (DataIntegrityViolationException e) {
            log.info("주간 운동 목표 첫 설정 경합으로 다시 쓴다. memberId={}", memberId, e);
            writer.apply(memberId, thisWeek, count);
        }
        return view(memberId, thisWeek);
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
        return new WeeklyWorkoutGoalView(true, current.get(), next.get());
    }

    /** 첫 주 표시는 그 행이 시작한 주에만 붙는다. 첫 주 행이 다음 주까지 이어져도 그 주는 첫 주가 아니다. */
    private static WeeklyWorkoutTarget toTarget(WeeklyWorkoutGoal goal, LocalDate weekStart) {
        boolean firstWeek =
                goal.isFirstWeek() && goal.getEffectiveWeekStartDate().equals(weekStart);
        return new WeeklyWorkoutTarget(weekStart, goal.getTargetCount().getValue(), firstWeek);
    }
}
