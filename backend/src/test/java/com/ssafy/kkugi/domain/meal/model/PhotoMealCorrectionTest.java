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

// 음식만 보고 고쳤는지 판단한다(Q-MEAL-17). 영역마다 그 영역의 순위 1 음식을 그대로 두면 고치지 않은 것이다(S15P31E101-660 T5~T8).
class PhotoMealCorrectionTest {

    private static final long RICE_ID = 7L;
    private static final long STEW_ID = 9L;
    private static final long TOFU_ID = 10L;

    // 영역 1 하나에 같은 음식의 대안 [1: 쌀밥(목록), 2: 돼지고기김치찌개(목록), 3: 순두부찌개(목록에 없음)]
    private static final List<RecognitionRegion> ALTERNATIVES =
            List.of(
                    RecognitionRegion.wholePhoto(
                            List.of(
                                    RecognitionCandidate.listed(
                                            1, "01", new BigDecimal("0.6"), food(RICE_ID, "쌀밥")),
                                    RecognitionCandidate.listed(
                                            2,
                                            "02",
                                            new BigDecimal("0.3"),
                                            food(STEW_ID, "돼지고기김치찌개")),
                                    PhotoFixtures.unlisted(3, "순두부찌개"))));

    // 영역 둘: [영역 1: 쌀밥(목록)], [영역 2: 돼지고기김치찌개(목록에 없음)]
    private static final List<RecognitionRegion> TWO_REGIONS =
            List.of(
                    new RecognitionRegion(
                            1,
                            null,
                            List.of(
                                    RecognitionCandidate.listed(
                                            1,
                                            "01",
                                            new BigDecimal("0.8"),
                                            PhotoFixtures.rice(RICE_ID)))),
                    new RecognitionRegion(2, null, List.of(PhotoFixtures.unlisted(1, "돼지고기김치찌개"))));

    private static final Map<String, MealItem> ITEMS =
            Map.of(
                    "rice210", item(RICE_ID, "쌀밥", 210).fromCandidate(1, 1),
                    "rice300", item(RICE_ID, "쌀밥", 300).fromCandidate(1, 1),
                    "stewRank2", item(STEW_ID, "돼지고기김치찌개", 300).fromCandidate(1, 2),
                    "tofuRank3", MealItem.unlisted("순두부찌개").fromCandidate(1, 3),
                    "searched", item(8L, "현미밥", 210).fromCandidate(1, 1),
                    "riceAsRank2", item(RICE_ID, "쌀밥", 210).fromCandidate(1, 2),
                    "added", MealItem.unlisted("김밥"));

    private static final Map<String, MealItem> TWO_REGION_ITEMS =
            Map.of(
                    "rice210", item(RICE_ID, "쌀밥", 210).fromCandidate(1, 1),
                    "rice300", item(RICE_ID, "쌀밥", 300).fromCandidate(1, 1),
                    "brownRice", item(8L, "현미밥", 210).fromCandidate(1, 1),
                    "stew", MealItem.unlisted(" 돼지고기김치찌개 ").fromCandidate(2, 1),
                    "stewRenamed", MealItem.unlisted("김치찌개").fromCandidate(2, 1),
                    "stewListed", item(STEW_ID, "돼지고기김치찌개", 300).fromCandidate(2, 1),
                    "added", MealItem.unlisted("김밥"));

    @ParameterizedTest(name = "한 영역 {0} -> {1}")
    @CsvSource({
        // T5 순위 1을 그대로 두면 양이 달라도 고치지 않은 것이다
        "'rice210', false",
        "'rice300', false",
        // T6 2·3순위를 고르면 고친 것이다
        "'stewRank2', true",
        "'tofuRank3', true",
        // T7 검색한 음식으로 바꾸거나 음식을 더하면 고친 것이다
        "'searched', true",
        "'rice210,added', true",
        "'added', true",
        // 2순위 행을 다시 순위 1 음식으로 바꾸면 순위 1 음식이므로 고치지 않은 것이다
        "'riceAsRank2', false"
    })
    void 한_영역에서_순위_1_음식인지_본다(String items, boolean corrected) {
        assertThat(PhotoMealCorrection.isCorrected(ALTERNATIVES, items(ITEMS, items)))
                .isEqualTo(corrected);
    }

    @Test
    void 영역을_빼면_고친_것이다() {
        assertThat(PhotoMealCorrection.isCorrected(ALTERNATIVES, List.of())).isTrue();
    }

    @ParameterizedTest(name = "두 영역 {0} -> {1}")
    @CsvSource({
        // T8 영역마다 순위 1을 그대로 두면 순서와 양에 상관없이 고치지 않은 것이다
        "'rice210,stew', false",
        "'rice300,stew', false",
        "'stew,rice210', false",
        // 영역 하나만 고르거나, 순위 1과 다른 음식이거나, 음식을 더하면 고친 것이다
        "'rice210', true",
        "'brownRice,stew', true",
        "'rice210,stew,added', true",
        "'rice210,stewRenamed', true",
        "'rice210,stewListed', true"
    })
    void 영역마다_순위_1_음식인지_본다(String items, boolean corrected) {
        assertThat(PhotoMealCorrection.isCorrected(TWO_REGIONS, items(TWO_REGION_ITEMS, items)))
                .isEqualTo(corrected);
    }

    @Test
    void 인식에_실패한_사진은_판단하지_않는다() {
        assertThatThrownBy(
                        () ->
                                PhotoMealCorrection.isCorrected(
                                        List.of(), List.of(MealItem.unlisted("김밥"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static List<MealItem> items(Map<String, MealItem> items, String keys) {
        return List.of(keys.split(",")).stream().map(items::get).toList();
    }

    private static Food food(long id, String name) {
        return PhotoFixtures.withId(
                new Food("S-" + name, name, per100g("130", "28.1", "2.5", "0.3"), 210, true), id);
    }

    private static MealItem item(long id, String name, int grams) {
        return MealItem.ofFood(
                id, name, per100g("130", "28.1", "2.5", "0.3"), new FoodAmount(grams));
    }
}
