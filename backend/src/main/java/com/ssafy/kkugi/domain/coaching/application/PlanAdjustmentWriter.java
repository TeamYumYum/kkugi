package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustment;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentOutcome;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentRepository;
import com.ssafy.kkugi.domain.coaching.model.PlanSource;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주간 재조정의 마지막 단계: 쓰기(구현 기준 4.1, S15P31E101-498 D3·D4). 계산이 끝난 뒤 짧은 트랜잭션에서 잠그고 쓴다. 잠금 순서는 오늘 하루 목표,
 * 계획이다({@link CoachingPlanWriter#replace}와 같다).
 */
@Component
@RequiredArgsConstructor
public class PlanAdjustmentWriter {

    private static final TargetCalculator CALCULATOR = new TargetCalculator();

    private final CoachingPlanRepository plans;
    private final DailyGoalRepository dailyGoals;
    private final PlanAdjustmentRepository adjustments;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WeeklyAdjustResult apply(
            AdjustmentSnapshot snap, AdjustOutcome outcome, LocalDate day, LocalDate week) {
        long memberId = snap.memberId();
        Optional<DailyGoal> todayGoal = dailyGoals.findForUpdate(memberId, day);
        Optional<CoachingPlan> locked = plans.findOpenForUpdate(memberId);
        if (locked.isEmpty()) {
            return WeeklyAdjustResult.SKIPPED;
        }
        CoachingPlan open = locked.get();
        return switch (outcome) {
            case AdjustOutcome.Failed failed -> WeeklyAdjustResult.FAILED;
            case AdjustOutcome.Held held -> {
                open.refreshEstimate(held.estimate(), held.basis());
                record(memberId, week, PlanAdjustmentOutcome.HELD, held.basis().holdReason(), null);
                yield WeeklyAdjustResult.HELD;
            }
            case AdjustOutcome.Adjusted adjusted -> {
                // 읽을 때 본 출처로 판단한다. 계산하는 사이 회원이 고친 값은 알지 못한다
                if (snap.source() == PlanSource.MANUAL) {
                    open.refreshEstimate(adjusted.estimate(), adjusted.basis());
                    record(memberId, week, PlanAdjustmentOutcome.MANUAL_KEPT, null, null);
                    yield WeeklyAdjustResult.MANUAL_KEPT;
                }
                open.close(day);
                plans.flush();
                CoachingPlan next =
                        plans.saveAndFlush(
                                CoachingPlan.weekly(
                                        memberId,
                                        snap.input(),
                                        adjusted.targetKcal(),
                                        CALCULATOR.ratioFor(snap.input(), adjusted.targetKcal()),
                                        adjusted.estimate(),
                                        adjusted.basis(),
                                        day));
                todayGoal.ifPresent(goal -> goal.retarget(next));
                record(memberId, week, PlanAdjustmentOutcome.ADJUSTED, null, next.getId());
                yield WeeklyAdjustResult.ADJUSTED;
            }
        };
    }

    private void record(
            long memberId,
            LocalDate week,
            PlanAdjustmentOutcome outcome,
            String reason,
            Long programId) {
        adjustments.saveAndFlush(PlanAdjustment.of(memberId, week, outcome, reason, programId));
    }
}
