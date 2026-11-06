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
 * 계획이다(직접 수정 {@link CoachingPlanWriter#setManualTarget}과 같다).
 *
 * <p>③ 잠근 열린 버전이 스냅숏을 읽을 때의 버전과 같을 때만 쓴다(D3). 계산하는 사이 회원이 직접 고치거나 다시 계산해 새 버전이 열렸으면, 옛 버전으로 계산한 결과를
 * 버리고 DISCARDED로 남긴다. 회원이 한 일이 배치 결과보다 우선한다. 출처도 잠근 버전에서 다시 읽는다(D4).
 *
 * <p>버전 ID만으로는 부족하다. 프로필 변경은 새 버전을 열지 않고 같은 행에 재계산 대기만 켠다. 그래서 행의 {@code updated_at}도 함께 비교한다 (리뷰
 * U1). 같지 않으면 옛 프로필로 계산한 결과이므로 버린다.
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
        if (!open.getId().equals(snap.planId())
                || !open.getUpdatedAt().equals(snap.planUpdatedAt())) {
            record(memberId, week, PlanAdjustmentOutcome.DISCARDED, "STALE", null);
            return WeeklyAdjustResult.DISCARDED;
        }
        return switch (outcome) {
            case AdjustOutcome.Failed failed -> WeeklyAdjustResult.FAILED;
            case AdjustOutcome.Held held -> {
                open.refreshEstimate(snap.input(), held.estimate(), held.basis());
                record(memberId, week, PlanAdjustmentOutcome.HELD, held.basis().holdReason(), null);
                yield WeeklyAdjustResult.HELD;
            }
            case AdjustOutcome.Adjusted adjusted -> {
                if (open.getSource() == PlanSource.MANUAL) {
                    open.refreshEstimate(snap.input(), adjusted.estimate(), adjusted.basis());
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

    /** 다시 계산의 쓰기 결과(S15P31E101-499 D2). */
    public enum RecalcWrite {
        /** 새 버전을 열었다. */
        APPLIED,
        /** 읽은 뒤 계획이 바뀌어 아무것도 쓰지 않았다. */
        STALE,
        /** 열린 계획이 없다(탈퇴). */
        GONE
    }

    /**
     * 다시 계산의 쓰기(REQ-COACH-17, S15P31E101-499 D1·D2). 주간 쓰기와 같은 잠금 순서와 버전 비교를 쓴다. 다른 점은 셋이다. 회원이 고른
     * 일이라 직접 수정한 버전도 바꾼다. 기록이 부족해 유지가 나오면 지금 프로필로 기본 공식 버전을 연다. 바뀐 프로필이 바로 반영되게 하기 위해서다. 주간 조정 기록은
     * 남기지 않는다(구현 기준 1장 정책 4). 실패 결과는 부르는 쪽이 먼저 걸러 여기 오지 않는다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RecalcWrite applyRecalc(AdjustmentSnapshot snap, AdjustOutcome outcome, LocalDate day) {
        long memberId = snap.memberId();
        Optional<DailyGoal> todayGoal = dailyGoals.findForUpdate(memberId, day);
        Optional<CoachingPlan> locked = plans.findOpenForUpdate(memberId);
        if (locked.isEmpty()) {
            return RecalcWrite.GONE;
        }
        CoachingPlan open = locked.get();
        if (!open.getId().equals(snap.planId())
                || !open.getUpdatedAt().equals(snap.planUpdatedAt())) {
            return RecalcWrite.STALE;
        }
        CoachingPlan replacement =
                switch (outcome) {
                    // 출발점 고정: 추정은 학습한 값 대신 보낸 값을 잇고, 근거에 출발 목표를 단다. 같은 기록이 추정에 거듭 들어가지 않고,
                    // 주당 변화폭은 늘 같은 출발 목표에서 재어진다. 학습은 주간 재조정만 한다
                    case AdjustOutcome.Adjusted adjusted ->
                            CoachingPlan.weekly(
                                    memberId,
                                    snap.input(),
                                    adjusted.targetKcal(),
                                    CALCULATOR.ratioFor(snap.input(), adjusted.targetKcal()),
                                    snap.request().estimate(),
                                    adjusted.basis()
                                            .withAnchor(snap.request().previousTargetKcal()),
                                    day);
                    case AdjustOutcome.Held held ->
                            CoachingPlan.byFormula(memberId, snap.input(), CALCULATOR, day);
                    case AdjustOutcome.Failed failed ->
                            throw new IllegalArgumentException("실패 결과는 쓰지 않는다: " + failed);
                };
        open.close(day);
        plans.flush();
        CoachingPlan next = plans.saveAndFlush(replacement);
        todayGoal.ifPresent(goal -> goal.retarget(next));
        return RecalcWrite.APPLIED;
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
