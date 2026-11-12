package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.UUID;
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

    // ---- 개인 음식(S15P31E101-656) ----

    private static final UUID CLIENT = UUID.fromString("0b7c4a52-8f3e-4d1a-9c6b-2e5f7a8d9c10");

    private static Food member(
            Integer grams, Integer kcal, String carb, String protein, String fat) {
        return Food.memberOwned(
                1L,
                CLIENT,
                "할머니 손만두",
                grams,
                kcal,
                carb == null ? null : new BigDecimal(carb),
                protein == null ? null : new BigDecimal(protein),
                fat == null ? null : new BigDecimal(fat));
    }

    // T1
    @Test
    void 개인_음식은_1회분_영양을_100그램당으로_바꾸고_1회_섭취량을_기준_중량으로_둔다() {
        Food food = member(200, 450, "55.5", null, null);

        assertThat(food.getNutritionPer100g())
                .isEqualTo(
                        new NutritionPer100g(
                                new BigDecimal("225"),
                                new BigDecimal("27.75"),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO));
        assertThat(food.getServingGrams()).isEqualTo(200);
        assertThat(food.initialAmountGrams()).isEqualTo(200);
        assertThat(food.getCatalogSource()).isEqualTo(Food.MEMBER_SOURCE);
        assertThat(food.getSourceId()).isEqualTo("MEMBER:" + CLIENT);
        assertThat(food.getOwnerMemberId()).isEqualTo(1L);
        assertThat(food.isOwnedBy(1L)).isTrue();
        assertThat(food.isOwnedBy(2L)).isFalse();
        assertThat(food.isActive()).isTrue();
    }

    // T1. 칼로리 0은 받는다(블랙커피)
    @Test
    void 칼로리_0인_개인_음식을_만든다() {
        assertThat(member(355, 0, null, null, null).getNutritionPer100g())
                .isEqualTo(NutritionPer100g.ZERO);
    }

    // T2
    @Test
    void 개인_음식의_필수_값과_범위를_지킨다() {
        assertInvalid(() -> member(200, null, null, null, null));
        assertInvalid(() -> member(null, 450, null, null, null));
        assertInvalid(() -> member(0, 0, null, null, null));
        assertInvalid(() -> member(5001, 450, null, null, null));
        assertInvalid(() -> member(200, -1, null, null, null));
        assertInvalid(() -> member(200, 450, "-0.1", null, null));
        assertInvalid(() -> Food.memberOwned(1L, null, "만두", 200, 450, null, null, null));
        assertInvalid(() -> Food.memberOwned(1L, CLIENT, "   ", 200, 450, null, null, null));
        assertInvalid(() -> Food.memberOwned(1L, CLIENT, null, 200, 450, null, null, null));
        assertInvalid(
                () -> Food.memberOwned(1L, CLIENT, "가".repeat(51), 200, 450, null, null, null));
        assertThat(member(5000, 450, null, null, null).getServingGrams()).isEqualTo(5000);
    }

    // T3
    @Test
    void 물리적으로_불가능한_영양은_거절하고_경계값은_받는다() {
        assertInvalid(() -> member(100, 1000, null, null, null));
        assertInvalid(() -> member(50, 100, "40", null, "20"));
        assertThat(member(100, 900, null, null, null).getNutritionPer100g().kcal())
                .isEqualByComparingTo("900");
        assertThat(member(100, 400, "50", "30", "20").getServingGrams()).isEqualTo(100);
    }

    // 리뷰 U1. 지수 표기의 아주 큰 값과 아주 긴 소수는 반올림 전에 바로 거절한다
    @Test
    void 지수_표기의_극단값은_반올림_전에_바로_거절한다() {
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                java.time.Duration.ofSeconds(1),
                () -> {
                    assertInvalid(() -> member(200, 450, "1E+50000000", null, null));
                    assertInvalid(() -> member(200, 450, null, "1E-50000000", null));
                    assertInvalid(() -> member(200, 450, null, null, "0.0000001"));
                });
        assertThat(member(200, 450, "0.000001", null, null).getNutritionPer100g().carbohydrateG())
                .isEqualByComparingTo("0");
    }

    // T4
    @Test
    void 개인_음식_이름은_앞뒤_공백을_뺀다() {
        assertThat(Food.memberOwned(1L, CLIENT, "  만두  ", 200, 450, null, null, null).getName())
                .isEqualTo("만두");
    }

    // T5
    @Test
    void 자기_개인_음식만_숨기고_다시_숨겨도_그대로다() {
        Food food = member(200, 450, null, null, null);

        food.hideBy(1L);
        food.hideBy(1L);
        assertThat(food.isActive()).isFalse();

        Food others = member(200, 450, null, null, null);
        assertThatThrownBy(() -> others.hideBy(2L))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        assertThat(others.isActive()).isTrue();

        Food catalog = new Food("D101-1", "김밥", GIMBAP, 230, true);
        assertThatThrownBy(() -> catalog.hideBy(1L)).isInstanceOf(BusinessException.class);
        assertThat(catalog.isActive()).isTrue();
    }
}
