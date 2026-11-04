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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 한 명의 주간 목표 재조정(REQ-COACH-14, S15P31E101-498).
 *
 * <p>① 처음 구현: 한 트랜잭션 안에서 하루 목표와 계획을 잠그고, 잠금을 쥔 채 계산 서버를 부른 뒤 쓴다. 구조가 단순하고 덮어쓰기가 생기지 않는다. 대신 계산 서버를
 * 기다리는 동안 그 회원의 계획 행 잠금과 DB 커넥션을 쥐고 있다.
 */
@Service
@RequiredArgsConstructor
public class PlanAdjustmentService {

    private static final TargetCalculator CALCULATOR = new TargetCalculator();

    private final CoachingPlanRepository plans;
    private final DailyGoalRepository dailyGoals;
    private final PlanAdjustmentRepository adjustments;
    private final AdjustmentSnapshotReader reader;
    private final PlanAdjuster adjuster;
    private final CoachingToday today;

    @Transactional
    public WeeklyAdjustResult adjustWeekly(long memberId) {
        LocalDate day = today.get();
        LocalDate week = today.weekStart();
        if (adjustments.existsByMemberIdAndWeekStartDate(memberId, week)) {
            return WeeklyAdjustResult.SKIPPED;
        }
        // 잠금 순서는 오늘 하루 목표, 계획이다(CoachingPlanWriter.replace와 같다)
        Optional<DailyGoal> todayGoal = dailyGoals.findForUpdate(memberId, day);
        Optional<CoachingPlan> locked = plans.findOpenForUpdate(memberId);
        Optional<AdjustmentSnapshot> snapshot = reader.read(memberId, day);
        if (locked.isEmpty() || snapshot.isEmpty()) {
            return WeeklyAdjustResult.SKIPPED;
        }
        CoachingPlan open = locked.get();
        AdjustmentSnapshot snap = snapshot.get();

        // 잠금을 쥔 채 계산 서버를 기다린다
        AdjustOutcome outcome = adjuster.adjust(snap.request());

        return switch (outcome) {
            case AdjustOutcome.Failed failed -> WeeklyAdjustResult.FAILED;
            case AdjustOutcome.Held held -> {
                open.refreshEstimate(held.estimate(), held.basis());
                record(memberId, week, PlanAdjustmentOutcome.HELD, held.basis().holdReason(), null);
                yield WeeklyAdjustResult.HELD;
            }
            case AdjustOutcome.Adjusted adjusted -> {
                if (open.getSource() == PlanSource.MANUAL) {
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
