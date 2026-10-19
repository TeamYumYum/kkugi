package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// 플랜 T8. 영양 비율은 합이 100이다(모델 문서 1.2).
class MacroRatioTest {

    @Test
    void calculatedRatioSumsToHundred() {
        PlanInput input =
                new PlanInput(
                        Gender.MALE,
                        LocalDate.of(1996, 1, 1),
                        new BigDecimal("175"),
                        new BigDecimal("70"),
                        HealthGoal.LOSE,
                        ActivityLevel.MODERATE);
        MacroRatio ratio =
                new TargetCalculator().calculate(input, LocalDate.of(2026, 10, 19)).ratio();

        assertThat(ratio.carbPercent().add(ratio.proteinPercent()).add(ratio.fatPercent()))
                .isEqualByComparingTo("100");
        // Python macro_kcal_ratios (0.388, 0.272, 0.339)와 같은 값. 탄수화물은 나머지라 38.9
        assertThat(ratio.proteinPercent()).isEqualByComparingTo("27.2");
        assertThat(ratio.fatPercent()).isEqualByComparingTo("33.9");
        assertThat(ratio.carbPercent()).isEqualByComparingTo("38.9");
    }

    @Test
    void rejectsSumOtherThanHundred() {
        assertThatThrownBy(
                        () ->
                                new MacroRatio(
                                        new BigDecimal("40"),
                                        new BigDecimal("30"),
                                        new BigDecimal("20")))
                .isInstanceOf(BusinessException.class);
    }
}
