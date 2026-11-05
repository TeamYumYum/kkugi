package com.ssafy.kkugi.domain.coaching.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * 목표 칼로리 기본 공식(Q-COACH-01, ai/docs/nutrition-calculation.md). AI가 계획을 만들지 못해도 이 계산은 서버 안에서 끝난다
 * (REQ-COACH-02). 애그리거트 하나에 속하지 않는 규칙이라 도메인 서비스로 둔다(ADR-0016).
 *
 * <ol>
 *   <li>기초대사량(Mifflin-St Jeor) = 10×체중 + 6.25×키 − 5×나이 + 성별 상수
 *   <li>총 소비 = 기초대사량 × 활동 계수
 *   <li>목표 가감 = 체중 × 주당 체중 변화율 ÷ 100 × 7,700 ÷ 7. 감량 중 BMI 18.5 미만, 증량 중 BMI 25 초과면 0
 *   <li>목표 칼로리 = max(총 소비 + 목표 가감, 성별 하한)
 *   <li>단백질 g = 체중 × 목표별 g/kg
 *   <li>남은 칼로리를 탄수화물·지방 가중치로 나눠 g으로 바꾼다
 * </ol>
 *
 * <p>중간값은 반올림하지 않고 결과만 소수 첫째 자리로 반올림한다. 영양 비율은 반올림한 결과로 구한다. 첫 추정 상태는 총 소비와 처음 불확실성이다. 목표 가감 식은 주간
 * 재조정(ai/app/services/adjust_service.py {@code rate_kcal})과 같다(S15P31E101-497).
 */
public final class TargetCalculator {

    private static final int CARB_KCAL_PER_G = 4;
    private static final int PROTEIN_KCAL_PER_G = 4;
    private static final int FAT_KCAL_PER_G = 9;
    private static final double KCAL_PER_KG = 7700;
    private static final double BMI_LOSE_STOP = 18.5;
    private static final double BMI_GAIN_STOP = 25.0;

    /**
     * @param today 한국 시간 기준 오늘. 나이 계산에 쓴다(REQ-NF-06)
     */
    public NutritionTarget calculate(PlanInput input, LocalDate today) {
        double weight = input.weightKg().doubleValue();
        double height = input.heightCm().doubleValue();
        int age = input.ageOn(today);
        Gender gender = input.gender();
        HealthGoal goal = input.healthGoal();

        double bmr = 10 * weight + 6.25 * height - 5 * age + gender.bmrConstant;
        double tdee = bmr * input.activityLevel().multiplier;
        // 소수 둘째 자리로 반올림해 비교한다. 140cm 49kg처럼 정확히 25.0인 BMI가 이진값 오차로 25.000000000000004가 되지 않게 한다
        double bmi = Math.round(weight / Math.pow(height / 100, 2) * 100) / 100.0;
        boolean goalCheckNeeded =
                (goal == HealthGoal.LOSE && bmi < BMI_LOSE_STOP)
                        || (goal == HealthGoal.GAIN && bmi > BMI_GAIN_STOP);
        // 주간 재조정(adjust_service.rate_kcal)처럼 소수 첫째 자리로 반올림한 뒤 더한다. 두 구현이 같은 첫 목표를 내게 한다
        double rateKcal =
                goalCheckNeeded
                        ? 0
                        : round1(weight * goal.weeklyRatePercent / 100 * KCAL_PER_KG / 7)
                                .doubleValue();
        double targetKcal = Math.max(tdee + rateKcal, gender.minTargetKcal);

        Macros macros = macros(weight, goal, targetKcal);
        EstimateState estimate =
                new EstimateState(round1(tdee).doubleValue(), EstimateState.INITIAL_VARIANCE);
        return new NutritionTarget(
                macros.target,
                macros.carb,
                macros.protein,
                macros.fat,
                macros.ratio,
                estimate,
                goalCheckNeeded);
    }

    /** 주간 재조정이 정한 목표 칼로리의 영양 비율(S15P31E101-498). 첫 목표와 같은 규칙(체중당 단백질, 나머지를 탄수화물·지방에 배분)이다. */
    public MacroRatio ratioFor(PlanInput input, BigDecimal targetKcal) {
        return macros(input.weightKg().doubleValue(), input.healthGoal(), targetKcal.doubleValue())
                .ratio;
    }

    private static Macros macros(double weight, HealthGoal goal, double targetKcal) {
        double proteinG = weight * goal.proteinPerKg;
        double remainingKcal = targetKcal - proteinG * PROTEIN_KCAL_PER_G;
        int weightSum = goal.carbWeight + goal.fatWeight;
        double carbG = remainingKcal * goal.carbWeight / weightSum / CARB_KCAL_PER_G;
        double fatG = remainingKcal * goal.fatWeight / weightSum / FAT_KCAL_PER_G;

        BigDecimal target = round1(targetKcal);
        BigDecimal protein = round1(proteinG);
        BigDecimal fat = round1(fatG);
        // 비율은 반올림한 g과 목표 칼로리로 구한다. plan_service.py의 macro_kcal_ratios와 같은 순서다
        MacroRatio ratio =
                MacroRatio.fromProteinAndFat(
                        percent(protein, PROTEIN_KCAL_PER_G, target),
                        percent(fat, FAT_KCAL_PER_G, target));
        return new Macros(target, round1(carbG), protein, fat, ratio);
    }

    private record Macros(
            BigDecimal target,
            BigDecimal carb,
            BigDecimal protein,
            BigDecimal fat,
            MacroRatio ratio) {}

    private static BigDecimal percent(BigDecimal grams, int kcalPerGram, BigDecimal targetKcal) {
        return grams.multiply(BigDecimal.valueOf(kcalPerGram))
                .multiply(BigDecimal.valueOf(100))
                .divide(targetKcal, 1, RoundingMode.HALF_UP);
    }

    /**
     * Python {@code round(x, 1)}과 같은 값을 낸다. double에 실제로 저장된 이진값 그대로 BigDecimal로 바꾸고 정확히 반이면 짝수 쪽으로
     * 보낸다. {@code BigDecimal.valueOf}와 HALF_UP을 쓰면 1521.25나 136.85 같은 경계에서 0.1씩 어긋난다.
     */
    private static BigDecimal round1(double value) {
        return new BigDecimal(value).setScale(1, RoundingMode.HALF_EVEN);
    }
}
