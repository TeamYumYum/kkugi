package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.NutritionPer100gTest.per100g;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MealItemTest {

    // T6
    @Test
    void 목록에_있는_음식은_영양을_가진다() {
        MealItem item = rice(210);

        assertThat(item.getFoodId()).isEqualTo(7L);
        assertThat(item.isListed()).isTrue();
        assertThat(item.nutrition().kcal()).isEqualTo(new BigDecimal("273"));
    }

    // T7
    @Test
    void 목록에_없는_음식은_이름만_받고_양과_영양이_0이다() {
        MealItem item = MealItem.unlisted("할머니 손만두");

        assertThat(item.getFoodId()).isNull();
        assertThat(item.isListed()).isFalse();
        assertThat(item.getAmount()).isEqualTo(FoodAmount.ZERO);
        assertThat(item.getNutritionPer100g()).isEqualTo(NutritionPer100g.ZERO);
        assertThat(item.nutrition()).isEqualTo(Nutrition.ZERO);
    }

    // T8
    @Test
    void 이름은_공백을_지우고_1자_이상_50자_이하다() {
        for (String invalid : new String[] {"  ", "가".repeat(51)}) {
            assertThatThrownBy(() -> MealItem.unlisted(invalid))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.INVALID_INPUT);
        }
        assertThat(MealItem.unlisted(" 김밥 ").getFoodName()).isEqualTo("김밥");
        assertThat(MealItem.unlisted("가".repeat(50)).getFoodName()).hasSize(50);
    }

    // T30
    @Test
    void 목록에_있는_음식의_양은_1g_이상이다() {
        assertThat(rice(1).getAmount().grams()).isEqualTo(1);
        assertThatThrownBy(() -> rice(0))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    static MealItem rice(int grams) {
        return MealItem.ofFood(
                7L, "쌀밥", per100g("130", "28.1", "2.5", "0.3"), new FoodAmount(grams));
    }
}
