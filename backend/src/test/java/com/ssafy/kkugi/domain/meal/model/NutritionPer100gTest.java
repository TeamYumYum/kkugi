package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.NutritionTest.nutrition;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class NutritionPer100gTest {

    // T4
    @Test
    void 양을_곱해_화면_자릿수로_계산한다() {
        Nutrition amount = per100g("130", "28.1", "2.5", "0.3").amountFor(new FoodAmount(210));

        assertThat(amount).isEqualTo(nutrition("273", "59.0", "5.3", "0.6"));
    }

    // T5
    @Test
    void 첫째_자리_아래에서_반올림한다() {
        Nutrition amount = per100g("0", "0", "2.55", "0").amountFor(new FoodAmount(33));

        assertThat(amount.proteinG()).isEqualTo(new BigDecimal("0.8"));
    }

    // T24
    @Test
    void 반올림할_자리_아래가_5이면_올린다() {
        NutritionPer100g per100g = per100g("50", "0", "2.5", "0");

        assertThat(per100g.amountFor(new FoodAmount(1)).kcal()).isEqualTo(new BigDecimal("1"));
        assertThat(per100g.amountFor(new FoodAmount(2)).proteinG())
                .isEqualTo(new BigDecimal("0.1"));
    }

    // T29
    @Test
    void 정확한_값에서_한_번만_반올림한다() {
        Nutrition amount = per100g("1.65", "0", "0.83", "0").amountFor(new FoodAmount(30));

        assertThat(amount.kcal()).isEqualTo(new BigDecimal("0"));
        assertThat(amount.proteinG()).isEqualTo(new BigDecimal("0.2"));
    }

    static NutritionPer100g per100g(String kcal, String carbohydrate, String protein, String fat) {
        return new NutritionPer100g(
                new BigDecimal(kcal),
                new BigDecimal(carbohydrate),
                new BigDecimal(protein),
                new BigDecimal(fat));
    }
}
