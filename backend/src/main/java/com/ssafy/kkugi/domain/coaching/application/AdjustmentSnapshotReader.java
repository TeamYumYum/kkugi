package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.EstimateState;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.PlanSource;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주간 재조정의 첫 단계: 스냅숏 읽기(구현 기준 4.1, S15P31E101-498 D2·D6·D7·D8). 읽기 전용이고 잠그지 않는다. 읽은 값은 계산 요청 동안 바뀔 수
 * 있으므로, 쓰기 단계가 계획 버전 ID로 다시 확인한다.
 */
@Component
@RequiredArgsConstructor
public class AdjustmentSnapshotReader {

    /** 계산에 쓰는 기간. 오늘 전 14일이다(구현 기준 2.2). */
    static final int WINDOW_DAYS = 14;

    private static final TargetCalculator CALCULATOR = new TargetCalculator();

    private final CoachingPlanRepository plans;
    private final PlanInputSource inputs;
    private final MealQueryService meals;
    private final WeightRecordRepository weights;

    /** 열린 계획이 없거나 프로필이 없으면(탈퇴) 비어 있다. */
    @Transactional(readOnly = true)
    public Optional<AdjustmentSnapshot> read(long memberId, LocalDate today) {
        Optional<CoachingPlan> open = plans.findByMemberIdAndEndedOnIsNull(memberId);
        Optional<PlanInput> input = inputs.current(memberId);
        if (open.isEmpty() || input.isEmpty()) {
            return Optional.empty();
        }
        CoachingPlan plan = open.get();
        PlanInput now = input.get();
        LocalDate from = today.minusDays(WINDOW_DAYS);
        LocalDate to = today.minusDays(1);
        PlanAdjuster.Request request =
                new PlanAdjuster.Request(
                        estimateOf(plan, now, today),
                        previousTargetOf(plan),
                        new PlanAdjuster.Profile(
                                now.gender(), now.heightCm(), now.weightKg(), now.healthGoal()),
                        meals.dailyNutritionTotals(memberId, from, to).stream()
                                .map(
                                        d ->
                                                new PlanAdjuster.Intake(
                                                        d.date(), d.kcal(), d.mealCount()))
                                .toList(),
                        weightsOf(memberId, from, to));
        return Optional.of(
                new AdjustmentSnapshot(memberId, plan.getId(), plan.getUpdatedAt(), now, request));
    }

    /**
     * 지난 추정. 이 열이 생기기 전 계획은 {@code calc_input}의 공식 TDEE로 출발한다(D7). 성별·생년월일·키·활동량이 바뀌었으면 불확실성을 처음
     * 값으로 되돌린다(D6, 구현 기준 2.4). 체중은 매주 바뀌는 값이라 비교하지 않는다.
     */
    private static EstimateState estimateOf(CoachingPlan plan, PlanInput now, LocalDate today) {
        EstimateState estimate =
                plan.getEstimate() != null
                        ? plan.getEstimate()
                        : CALCULATOR.calculate(plan.getCalcInput(), today).estimate();
        return bodyChanged(plan.getCalcInput(), now)
                ? new EstimateState(estimate.tdeeKcal(), EstimateState.INITIAL_VARIANCE)
                : estimate;
    }

    /**
     * 주당 변화폭의 기준. 회원이 직접 고친 계획은 회원 값이 아니라 지난 추천값을 기준으로 둔다(리뷰 U2). 회원 값을 기준으로 두면 추천값이 회원 값을 따라 움직여,
     * 직접 수정 범위(추천값 ±20%)의 기준이 매주 회원 쪽으로 밀린다.
     */
    private static BigDecimal previousTargetOf(CoachingPlan plan) {
        // 다시 계산으로 연 버전은 그 다시 계산의 출발 목표를 잇는다. 그래서 연달아 눌러도 같은 출발점에서 계산한다(리뷰, 출발점 고정)
        if (plan.getBasis() != null && plan.getBasis().anchorTargetKcal() != null) {
            return plan.getBasis().anchorTargetKcal();
        }
        boolean manual = plan.getSource() == PlanSource.MANUAL;
        if (manual && plan.getBasis() != null && plan.getBasis().recommendedKcal() != null) {
            return plan.getBasis().recommendedKcal();
        }
        return plan.getTargetKcal();
    }

    private static boolean bodyChanged(PlanInput before, PlanInput now) {
        return before.gender() != now.gender()
                || !before.birthDate().equals(now.birthDate())
                || before.heightCm().compareTo(now.heightCm()) != 0
                || before.activityLevel() != now.activityLevel();
    }

    private List<PlanAdjuster.Weight> weightsOf(long memberId, LocalDate from, LocalDate to) {
        return weights
                .findByMemberIdAndRecordedOnBetweenOrderByRecordedOnAsc(memberId, from, to)
                .stream()
                .map(w -> new PlanAdjuster.Weight(w.getRecordedOn(), w.getWeight().getValue()))
                .toList();
    }
}
