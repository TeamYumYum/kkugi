package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.NutritionPer100gTest.per100g;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 플랜 S15P31E101-175 T1. 후보 [1: 쌀밥(목록, 210g), 2: 돼지고기김치찌개(목록에 없음)]에 대해 음식만 보고 고쳤는지 판단한다(Q-MEAL-17).
class PhotoMealCorrectionTest {

    private static final long RICE_ID = 7L;
    private static final List<RecognitionCandidate> CANDIDATES =
            List.of(
                    RecognitionCandidate.listed(
                            1, "01", new BigDecimal("0.8"), PhotoFixtures.rice(RICE_ID)),
                    PhotoFixtures.unlisted(2, "돼지고기김치찌개"));

    private static final Map<String, MealItem> ITEMS =
            Map.of(
                    "rice210", food(RICE_ID, "쌀밥", 210).fromCandidate(1),
                    "rice300", food(RICE_ID, "쌀밥", 300).fromCandidate(1),
                    "brownRice", food(8L, "현미밥", 210).fromCandidate(1),
                    "stew", MealItem.unlisted(" 돼지고기김치찌개 ").fromCandidate(2),
                    "stewRenamed", MealItem.unlisted("김치찌개").fromCandidate(2),
                    "stewListed", food(9L, "돼지고기김치찌개", 300).fromCandidate(2),
                    "added", MealItem.unlisted("김밥"));

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        "'rice210,stew', false",
        "'rice300,stew', false",
        "'stew,rice210', false",
        "'brownRice,stew', true",
        "'rice210', true",
        "'rice210,stew,added', true",
        "'rice210,stewRenamed', true",
        "'rice210,stewListed', true"
    })
    void 음식만_보고_고쳤는지_판단한다(String items, boolean corrected) {
        List<MealItem> mealItems = List.of(items.split(",")).stream().map(ITEMS::get).toList();

        assertThat(PhotoMealCorrection.isCorrected(CANDIDATES, mealItems)).isEqualTo(corrected);
    }

    @Test
    void 인식에_실패한_사진은_판단하지_않는다() {
        assertThatThrownBy(
                        () ->
                                PhotoMealCorrection.isCorrected(
                                        List.of(), List.of(MealItem.unlisted("김밥"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static MealItem food(long id, String name, int grams) {
        return MealItem.ofFood(
                id, name, per100g("130", "28.1", "2.5", "0.3"), new FoodAmount(grams));
    }
}
