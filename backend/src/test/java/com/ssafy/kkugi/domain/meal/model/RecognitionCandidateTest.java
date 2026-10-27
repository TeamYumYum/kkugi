package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

// 플랜 T3. 인식 후보의 매핑과 영양(모델 1.1 "인식 후보의 음식", 1.2 인식 후보).
class RecognitionCandidateTest {

    @Test
    void 제공량이_미상인_음식도_영양을_잃지_않고_100그램_입력으로_시작한다() {
        Food food =
                PhotoFixtures.withId(
                        new Food(
                                "CATALOG-1",
                                "테스트음식",
                                NutritionPer100gTest.per100g("120", "20", "4", "3"),
                                null,
                                true),
                        100L);
        RecognitionCandidate candidate = RecognitionCandidate.listed(1, "01", BigDecimal.ONE, food);
        assertThat(candidate.isListed()).isTrue();
        assertThat(candidate.getAmount()).isEqualTo(new FoodAmount(100));
        assertThat(candidate.nutrition().kcal()).isEqualByComparingTo("120");
    }

    @Test
    void 목록에_있는_음식은_기준_중량과_그_양의_영양을_가진다() {
        RecognitionCandidate candidate =
                RecognitionCandidate.listed(
                        1, "01011001", new BigDecimal("0.91234"), PhotoFixtures.rice(7L));

        assertThat(candidate.getRank()).isEqualTo(1);
        assertThat(candidate.getFoodId()).isEqualTo(7L);
        assertThat(candidate.isListed()).isTrue();
        assertThat(candidate.getFoodName()).isEqualTo("쌀밥");
        assertThat(candidate.getAmount()).isEqualTo(new FoodAmount(210));
        assertThat(candidate.getModelFoodCode()).isEqualTo("01011001");
        assertThat(candidate.getConfidence()).isEqualByComparingTo("0.9123");
        // 모델 1.1의 예: 100g당 130kcal, 28.1, 2.5, 0.3인 음식 210g -> 273kcal, 59.0, 5.3, 0.6
        assertThat(candidate.nutrition())
                .isEqualTo(
                        new Nutrition(
                                new BigDecimal("273"),
                                new BigDecimal("59.0"),
                                new BigDecimal("5.3"),
                                new BigDecimal("0.6")));
    }

    @Test
    void 목록에_없는_음식은_이름만_있고_양과_영양이_0이다() {
        RecognitionCandidate candidate =
                RecognitionCandidate.unlisted(2, "07021003", new BigDecimal("0.2"), "돼지고기김치찌개");

        assertThat(candidate.getFoodId()).isNull();
        assertThat(candidate.isListed()).isFalse();
        assertThat(candidate.getFoodName()).isEqualTo("돼지고기김치찌개");
        assertThat(candidate.getAmount()).isEqualTo(FoodAmount.ZERO);
        assertThat(candidate.getNutritionPer100g()).isEqualTo(NutritionPer100g.ZERO);
        assertThat(candidate.nutrition()).isEqualTo(Nutrition.ZERO);
    }

    @Test
    void 이름은_1자_이상_50자_이하이고_공백을_지우지_않는다() {
        assertInvalid(() -> RecognitionCandidate.unlisted(1, "01", BigDecimal.ONE, " "));
        assertInvalid(() -> RecognitionCandidate.unlisted(1, "01", BigDecimal.ONE, null));
        assertInvalid(() -> RecognitionCandidate.unlisted(1, "01", BigDecimal.ONE, "가".repeat(51)));

        assertThat(RecognitionCandidate.unlisted(1, "01", BigDecimal.ONE, " 쌀밥").getFoodName())
                .isEqualTo(" 쌀밥");
        assertThat(
                        RecognitionCandidate.unlisted(1, "01", BigDecimal.ONE, "가".repeat(50))
                                .getFoodName())
                .hasSize(50);
    }

    @Test
    void 순위는_1에서_3이고_신뢰도는_0에서_1이며_분류_코드가_있다() {
        assertInvalid(() -> RecognitionCandidate.unlisted(0, "01", BigDecimal.ONE, "밥"));
        assertInvalid(() -> RecognitionCandidate.unlisted(4, "01", BigDecimal.ONE, "밥"));
        assertInvalid(() -> RecognitionCandidate.unlisted(1, "01", new BigDecimal("1.1"), "밥"));
        assertInvalid(() -> RecognitionCandidate.unlisted(1, "01", new BigDecimal("-0.1"), "밥"));
        assertInvalid(() -> RecognitionCandidate.unlisted(1, "01", null, "밥"));
        assertInvalid(() -> RecognitionCandidate.unlisted(1, " ", BigDecimal.ONE, "밥"));
        assertInvalid(() -> RecognitionCandidate.unlisted(1, "0".repeat(31), BigDecimal.ONE, "밥"));

        assertThat(RecognitionCandidate.unlisted(3, "01", BigDecimal.ZERO, "밥").getRank())
                .isEqualTo(3);
    }

    private static void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(IllegalArgumentException.class);
    }
}
