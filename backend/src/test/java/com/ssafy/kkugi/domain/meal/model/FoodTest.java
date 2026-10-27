package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class FoodTest {

    @Test
    void 제공량이_없으면_100그램을_입력_기본값으로_쓰고_원본_이름을_보존한다() {
        Food food = new Food("CATALOG-1", "테스트음식", GIMBAP, null, true, "테스트업체");
        assertThat(food.getServingGrams()).isNull();
        assertThat(food.initialAmountGrams()).isEqualTo(100);
        assertThat(food.getName()).isEqualTo("테스트음식");
        assertThat(food.searchName()).isEqualTo("테스트음식 [테스트업체]");
    }

    private static final NutritionPer100g GIMBAP =
            new NutritionPer100g(
                    new BigDecimal("140"),
                    new BigDecimal("19.98"),
                    new BigDecimal("4.84"),
                    new BigDecimal("4.55"));

    @Test
    void 이름과_100그램당_영양과_기준_중량으로_만든다() {
        Food food = new Food("D101-007000000-0001", "김밥", GIMBAP, 230, true);

        assertThat(food.getSourceId()).isEqualTo("D101-007000000-0001");
        assertThat(food.getName()).isEqualTo("김밥");
        assertThat(food.getNutritionPer100g()).isEqualTo(GIMBAP);
        assertThat(food.getServingGrams()).isEqualTo(230);
        assertThat(food.isActive()).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void 이름이_비면_만들_수_없다(String name) {
        assertInvalid(() -> new Food("D1", name, GIMBAP, 230, true));
    }

    @Test
    void 이름이_50자를_넘으면_만들_수_없다() {
        assertThat(new Food("D1", "가".repeat(50), GIMBAP, 230, true).getName()).hasSize(50);
        assertInvalid(() -> new Food("D1", "가".repeat(51), GIMBAP, 230, true));
    }

    @Test
    void 기준_중량은_1에서_5000그램이다() {
        assertInvalid(() -> new Food("D1", "김밥", GIMBAP, 0, true));
        assertInvalid(() -> new Food("D1", "김밥", GIMBAP, 5001, true));
        assertThat(new Food("D1", "김밥", GIMBAP, 1, true).getServingGrams()).isEqualTo(1);
        assertThat(new Food("D1", "김밥", GIMBAP, 5000, true).getServingGrams()).isEqualTo(5000);
    }

    @Test
    void 영양이_음수면_만들_수_없다() {
        assertInvalid(
                () ->
                        new Food(
                                "D1",
                                "김밥",
                                new NutritionPer100g(
                                        new BigDecimal("140"),
                                        new BigDecimal("19.98"),
                                        new BigDecimal("-3"),
                                        new BigDecimal("4.55")),
                                230,
                                true));
    }

    @Test
    void 원본_ID와_영양이_없으면_만들_수_없다() {
        assertInvalid(() -> new Food(" ", "김밥", GIMBAP, 230, true));
        assertInvalid(() -> new Food("D1", "김밥", null, 230, true));
    }

    private static void assertInvalid(Runnable creation) {
        assertThatThrownBy(creation::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }
}
