package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.NutritionPer100gTest.per100g;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.Test;

class MealItemTest {

    // T6
    @Test
    void 목록에_있는_음식은_영양을_가진다() {
        MealItem item = rice(210);

        assertThat(item.getFoodId()).isEqualTo(7L);
        assertThat(item.nutrition())
                .hasValueSatisfying(n -> assertThat(n.kcal()).isEqualByComparingTo("273.00"));
    }

    // T7
    @Test
    void 목록에_없는_음식은_영양이_없다() {
        MealItem item = MealItem.unlisted("할머니 손만두", new FoodAmount(200));

        assertThat(item.getFoodId()).isNull();
        assertThat(item.getNutritionPer100g()).isNull();
        assertThat(item.nutrition()).isEmpty();
    }

    // T8
    @Test
    void 이름은_공백을_지우고_1자_이상_50자_이하다() {
        for (String invalid : new String[] {"  ", "가".repeat(51)}) {
            assertThatThrownBy(() -> MealItem.unlisted(invalid, new FoodAmount(100)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.INVALID_INPUT);
        }
        assertThat(MealItem.unlisted(" 김밥 ", new FoodAmount(100)).getFoodName()).isEqualTo("김밥");
        assertThat(MealItem.unlisted("가".repeat(50), new FoodAmount(100)).getFoodName())
                .hasSize(50);
    }

    static MealItem rice(int grams) {
        return MealItem.ofFood(
                7L, "쌀밥", per100g("130", "28.1", "2.5", "0.3"), new FoodAmount(grams));
    }
}
