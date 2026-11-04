package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 플랜 S15P31E101-497 T1~T8. 기대값은 ai/docs/nutrition-calculation.md 예시와 같은 순서로 계산한 값이다.
// 목표 가감은 주간 체중 변화율 방식이다(Q-COACH-01, 2026-11-03). 속도 값은 ai/tests/test_adjust_service.py와 같다.
class TargetCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);
    private final TargetCalculator calculator = new TargetCalculator();

    /** TODAY에 만 age세가 되는 생년월일로 입력을 만든다. */
    private static PlanInput input(
            Gender gender,
            int age,
            int heightCm,
            int weightKg,
            HealthGoal goal,
            ActivityLevel act) {
        return new PlanInput(
                gender,
                LocalDate.of(TODAY.getYear() - age, 1, 1),
                BigDecimal.valueOf(heightCm),
                BigDecimal.valueOf(weightKg),
                goal,
                act);
    }

    @Test
    void documentExample() {
        NutritionTarget target =
                calculator.calculate(
                        input(Gender.MALE, 28, 175, 80, HealthGoal.LOSE, ActivityLevel.MODERATE),
                        TODAY);

        assertThat(target.targetKcal()).isEqualByComparingTo("2286.1");
        assertThat(target.proteinG()).isEqualByComparingTo("160.0");
        assertThat(target.carbG()).isEqualByComparingTo("219.5");
        assertThat(target.fatG()).isEqualByComparingTo("85.4");
    }

    @ParameterizedTest
    @CsvSource({
        "MALE,   30, 175, 70, LOSE,     MODERATE,    2170.6, 140.0, 214.7, 83.5",
        "FEMALE, 28, 160, 55, MAINTAIN, LIGHT,       1717.4,  88.0, 227.6, 50.6",
        "MALE,   25, 180, 75, GAIN,     ACTIVE,      3233.6, 165.0, 471.8, 76.3",
        "FEMALE, 60, 150, 45, LOSE,     SEDENTARY,   1200.0,  90.0, 112.0, 43.6",
        "MALE,   40, 170, 60, LOSE,     SEDENTARY,   1500.0, 120.0, 136.0, 52.9",
        // BMI 25.7로 증량 정지. 유지 속도로 계산한다
        "FEMALE, 35, 165, 70, GAIN,     VERY_ACTIVE, 2651.0, 154.0, 373.1, 60.3",
        "MALE,   20, 156, 59, LOSE,     LIGHT,       1696.8, 118.0, 163.3, 63.5",
        "MALE,   20, 152, 61, LOSE,     LIGHT,       1678.9, 122.0, 158.8, 61.7",
    })
    void matchesReferenceCases(
            Gender gender,
            int age,
            int height,
            int weight,
            HealthGoal goal,
            ActivityLevel act,
            String kcal,
            String protein,
            String carb,
            String fat) {
        NutritionTarget target =
                calculator.calculate(input(gender, age, height, weight, goal, act), TODAY);

        assertThat(target.targetKcal()).isEqualByComparingTo(kcal);
        assertThat(target.proteinG()).isEqualByComparingTo(protein);
        assertThat(target.carbG()).isEqualByComparingTo(carb);
        assertThat(target.fatG()).isEqualByComparingTo(fat);
    }

    @Test
    void appliesGenderFloor() {
        NutritionTarget female =
                calculator.calculate(
                        input(Gender.FEMALE, 60, 150, 45, HealthGoal.LOSE, ActivityLevel.SEDENTARY),
                        TODAY);
        NutritionTarget male =
                calculator.calculate(
                        input(Gender.MALE, 40, 170, 60, HealthGoal.LOSE, ActivityLevel.SEDENTARY),
                        TODAY);

        assertThat(female.targetKcal()).isEqualByComparingTo("1200");
        assertThat(male.targetKcal()).isEqualByComparingTo("1500");
    }

    // 여성 30세 160cm 60kg 보통 활동: 총 소비 1997.95. 60kg의 하루 속도는 감량 −330, 증량 +165다

    @Test
    void loseUsesWeeklyRate() {
        assertThat(kcalOf(HealthGoal.LOSE, 60)).isEqualByComparingTo("1668.0");
    }

    @Test
    void gainUsesWeeklyRate() {
        assertThat(kcalOf(HealthGoal.GAIN, 60)).isEqualByComparingTo("2162.9");
    }

    @Test
    void maintainEqualsTdee() {
        assertThat(kcalOf(HealthGoal.MAINTAIN, 60)).isEqualByComparingTo("1998.0");
    }

    @Test
    void stopsLosingBelowBmi18_5() {
        // 160cm 46kg는 BMI 18.0
        NutritionTarget target =
                calculator.calculate(
                        input(Gender.FEMALE, 30, 160, 46, HealthGoal.LOSE, ActivityLevel.MODERATE),
                        TODAY);

        assertThat(target.targetKcal()).isEqualByComparingTo("1781.0");
        assertThat(target.goalCheckNeeded()).isTrue();
    }

    @Test
    void stopsGainingAboveBmi25() {
        // 170cm 75kg는 BMI 26.0
        NutritionTarget target =
                calculator.calculate(
                        input(Gender.MALE, 30, 170, 75, HealthGoal.GAIN, ActivityLevel.MODERATE),
                        TODAY);

        assertThat(target.targetKcal()).isEqualByComparingTo("2584.6");
        assertThat(target.goalCheckNeeded()).isTrue();
    }

    @Test
    void bmiExactlyOnBoundaryDoesNotStop() {
        // 리뷰 U2. 200cm 74kg는 BMI 18.5, 140cm 49kg는 BMI 25.0이다. 경계값은 정지하지 않는다(미만·초과만 정지)
        NutritionTarget lose =
                calculator.calculate(
                        input(Gender.MALE, 30, 200, 74, HealthGoal.LOSE, ActivityLevel.MODERATE),
                        TODAY);
        NutritionTarget gain =
                calculator.calculate(
                        input(Gender.FEMALE, 30, 140, 49, HealthGoal.GAIN, ActivityLevel.MODERATE),
                        TODAY);

        assertThat(lose.goalCheckNeeded()).isFalse();
        assertThat(gain.goalCheckNeeded()).isFalse();
    }

    @Test
    void initialEstimateIsTdee() {
        NutritionTarget target =
                calculator.calculate(
                        input(Gender.FEMALE, 30, 160, 60, HealthGoal.LOSE, ActivityLevel.MODERATE),
                        TODAY);

        assertThat(target.estimate().tdeeKcal()).isEqualTo(1998.0);
        assertThat(target.estimate().variance()).isEqualTo(90_000.0);
        assertThat(target.goalCheckNeeded()).isFalse();
    }

    @Test
    void macroKcalSumsToTarget() {
        NutritionTarget target =
                calculator.calculate(
                        input(Gender.FEMALE, 33, 163, 58, HealthGoal.MAINTAIN, ActivityLevel.LIGHT),
                        TODAY);

        double macroKcal =
                target.proteinG().doubleValue() * 4
                        + target.carbG().doubleValue() * 4
                        + target.fatG().doubleValue() * 9;
        assertThat(macroKcal).isCloseTo(target.targetKcal().doubleValue(), within(1.0));
    }

    private BigDecimal kcalOf(HealthGoal goal, int weightKg) {
        return calculator
                .calculate(
                        input(Gender.FEMALE, 30, 160, weightKg, goal, ActivityLevel.MODERATE),
                        TODAY)
                .targetKcal();
    }
}
