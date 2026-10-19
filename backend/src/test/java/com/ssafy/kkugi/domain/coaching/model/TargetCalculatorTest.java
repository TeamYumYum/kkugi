package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 플랜 T1~T5. 기대값은 ai/docs/nutrition-calculation.md 예시와 ai/app/services/plan_service.py 계산값이다.
// 두 구현은 이 값으로 맞춘다(REQ-COACH-02).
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

        assertThat(target.targetKcal()).isEqualByComparingTo("2226.1");
        assertThat(target.proteinG()).isEqualByComparingTo("160.0");
        assertThat(target.carbG()).isEqualByComparingTo("211.5");
        assertThat(target.fatG()).isEqualByComparingTo("82.2");
    }

    @ParameterizedTest
    @CsvSource({
        "MALE,   30, 175, 70, LOSE,     MODERATE,    2055.6, 140.0, 199.4, 77.5",
        "FEMALE, 28, 160, 55, MAINTAIN, LIGHT,       1717.4,  88.0, 227.6, 50.6",
        "MALE,   25, 180, 75, GAIN,     ACTIVE,      3327.4, 165.0, 489.0, 79.0",
        "FEMALE, 60, 150, 45, LOSE,     SEDENTARY,   1200.0,  90.0, 112.0, 43.6",
        "MALE,   40, 170, 60, LOSE,     SEDENTARY,   1500.0, 120.0, 136.0, 52.9",
        "FEMALE, 35, 165, 70, GAIN,     VERY_ACTIVE, 2951.0, 154.0, 428.1, 69.2",
        // 반올림 경계. 목표 칼로리 1521.25(정확히 반), 탄수화물 136.85(이진값은 반보다 조금 작음)
        "MALE,   20, 156, 59, LOSE,     LIGHT,       1521.2, 118.0, 139.9, 54.4",
        "MALE,   20, 152, 61, LOSE,     LIGHT,       1514.4, 122.0, 136.8, 53.2",
    })
    void matchesPythonCases(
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

    @Test
    void goalAdjustsTarget() {
        BigDecimal maintain = kcal(HealthGoal.MAINTAIN);

        assertThat(kcal(HealthGoal.LOSE))
                .isEqualByComparingTo(maintain.subtract(BigDecimal.valueOf(500)));
        assertThat(kcal(HealthGoal.GAIN))
                .isEqualByComparingTo(maintain.add(BigDecimal.valueOf(300)));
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

    private BigDecimal kcal(HealthGoal goal) {
        return calculator
                .calculate(input(Gender.MALE, 30, 175, 70, goal, ActivityLevel.MODERATE), TODAY)
                .targetKcal();
    }
}
