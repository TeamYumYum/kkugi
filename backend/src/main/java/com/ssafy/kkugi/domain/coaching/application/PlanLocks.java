package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 목표를 바꾸는 쓰기의 잠금(구현 기준 4.1, S15P31E101-593). 주간 재조정, 다시 계산, 직접 수정이 같은 순서(오늘 하루 목표 → 열린 계획)로 잠근다.
 * 순서가 한 곳에 있어 경로가 서로 기다려도 순환하지 않는다. 탈퇴 삭제({@link CoachingMemberEraser})도 같은 순서로 지우므로 순서를 바꾸면 그쪽도 함께
 * 바꾼다. 잠금을 얻기까지 걸린 시간을 경로별 타이머로 남긴다. 부르는 쪽의 트랜잭션 안에서 불려야 잠금이 그 트랜잭션 끝까지 유지된다.
 */
@Component
@RequiredArgsConstructor
public class PlanLocks {

    /** 잠금 대기 시간. 태그 {@code path}는 weekly, recalc, manual 셋뿐이다(카디널리티 제한). */
    static final String METRIC = "coaching.plan.lock.wait";

    private final DailyGoalRepository dailyGoals;
    private final CoachingPlanRepository plans;
    private final MeterRegistry registry;

    /** 잠그는 쓰기 경로. 지표 태그 값이다. */
    public enum Path {
        WEEKLY("weekly"),
        RECALC("recalc"),
        MANUAL("manual");

        private final String tag;

        Path(String tag) {
            this.tag = tag;
        }
    }

    /**
     * 잠근 행. 오늘 하루 목표가 없으면 비어 있다(없는 행은 갭을 잠근다). 열린 계획이 없으면(탈퇴) 비어 있다.
     *
     * @param todayGoal 잠근 오늘 하루 목표
     * @param plan 잠근 열린 계획
     */
    public record Locked(Optional<DailyGoal> todayGoal, Optional<CoachingPlan> plan) {}

    /** 오늘 하루 목표와 열린 계획을 이 순서로 잠근다. */
    public Locked lock(long memberId, LocalDate today, Path path) {
        Timer.Sample sample = Timer.start(registry);
        try {
            Optional<DailyGoal> todayGoal = dailyGoals.findForUpdate(memberId, today);
            Optional<CoachingPlan> plan = plans.findOpenForUpdate(memberId);
            return new Locked(todayGoal, plan);
        } finally {
            sample.stop(
                    Timer.builder(METRIC)
                            .description("목표를 바꾸는 쓰기가 오늘 하루 목표와 열린 계획 잠금을 얻기까지 걸린 시간")
                            .tag("path", path.tag)
                            .publishPercentileHistogram()
                            .register(registry));
        }
    }
}
