package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LastMealBasisTest {
    private LastMealBasis basis(int target, int intake, String carb, String protein, String fat) {
        return new LastMealBasis(
                BigDecimal.valueOf(target),
                new MacroRatio(new BigDecimal("40"), new BigDecimal("30"), new BigDecimal("30")),
                intake,
                new BigDecimal(carb),
                new BigDecimal(protein),
                new BigDecimal(fat));
    }

    @Test
    void goalMet_atNinetyPercent() {
        assertThat(basis(1000, 899, "0", "0", "0").isGoalMet()).isFalse();
        assertThat(basis(1000, 900, "0", "0", "0").isGoalMet()).isTrue();
        assertThat(basis(1000, 1200, "0", "0", "0").isGoalMet()).isTrue();
    }

    @Test
    void macroTargets() {
        assertThat(basis(2000, 1600, "0", "0", "0").macroTargets())
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of(
                                LastMealMacro.CARBOHYDRATE,
                                new BigDecimal("200.0"),
                                LastMealMacro.PROTEIN,
                                new BigDecimal("150.0"),
                                LastMealMacro.FAT,
                                new BigDecimal("66.7")));
    }

    @Test
    void deficientMacros() {
        assertThat(basis(2000, 1600, "185", "100", "45").deficientMacros())
                .containsExactlyInAnyOrder(LastMealMacro.PROTEIN, LastMealMacro.FAT);
    }

    @Test
    void deficientMacros_none() {
        assertThat(basis(2000, 1600, "180", "135", "60.03").deficientMacros()).isEmpty();
    }

    @Test
    void recommendationFocus_fallsBackToLowestRate() {
        assertThat(basis(2000, 1600, "185", "100", "45").recommendationFocus())
                .containsExactlyInAnyOrder(LastMealMacro.PROTEIN, LastMealMacro.FAT);
        assertThat(basis(2000, 1790, "190", "138", "65").recommendationFocus())
                .containsExactly(LastMealMacro.PROTEIN);
    }

    @Test
    void kcalRange() {
        LastMealBasis.KcalRange range = basis(2000, 1600, "0", "0", "0").recommendableKcalRange();
        assertThat(range.lower()).isEqualByComparingTo("200");
        assertThat(range.upper()).isEqualByComparingTo("600");
        assertThat(basis(1000, 1200, "0", "0", "0").recommendableKcalRange().lower())
                .isEqualByComparingTo("0");
    }

    @Test
    void adjustGrams_shrinkAndGrow() {
        LastMealBasis basis = basis(2000, 1600, "0", "0", "0");
        assertThat(basis.adjustGrams(new BigDecimal("200"), 400)).hasValue(300);
        assertThat(basis.adjustGrams(new BigDecimal("200"), 50)).hasValue(100);
        assertThat(basis.adjustGrams(new BigDecimal("200"), 200)).hasValue(200);
        // 경계에서 정수 그램의 올림·내림과 불가능한 범위를 확인한다.
        assertThat(basis.adjustGrams(new BigDecimal("165"), 1)).hasValue(122);
        assertThat(basis.adjustGrams(new BigDecimal("165"), 500)).hasValue(363);
    }

    @Test
    void adjustGrams_allows2000gButRejectsMore() {
        // 하한이 2300kcal이면 115kcal/100g은 2000g, 114kcal/100g은 2018g이 필요하다.
        LastMealBasis large = basis(3000, 400, "0", "0", "0");
        assertThat(large.adjustGrams(new BigDecimal("115"), 100)).hasValue(2000);
        assertThat(large.adjustGrams(new BigDecimal("114"), 100)).isEmpty();
        // 이미 열량 범위 안에 있는 양에도 2000g 상한을 적용한다.
        assertThat(large.adjustGrams(new BigDecimal("115"), 2001)).isEmpty();
    }

    @Test
    void adjustGrams_impossible() {
        LastMealBasis basis = basis(2000, 1600, "0", "0", "0");
        assertThat(basis.adjustGrams(BigDecimal.ZERO, 100)).isEmpty();
        assertThat(basis.adjustGrams(BigDecimal.ONE, 100)).isEmpty();
        // 경계에서 정수 그램의 올림·내림과 불가능한 범위를 확인한다.
        assertThat(basis(1, 0, "0", "0", "0").adjustGrams(new BigDecimal("200"), 1)).isEmpty();
    }
}
