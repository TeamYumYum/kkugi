package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.MealItemTest.rice;
import static com.ssafy.kkugi.domain.meal.model.NutritionPer100gTest.per100g;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class MealTest {

    static final String CLIENT_UUID = "3f2b8c1e-9d4a-4f6b-8e2c-1a7d5b9c0e34";
    static final long MEMBER_ID = 1L;

    // T9
    @Test
    void 오늘_0시부터_지금까지_기록할_수_있다() {
        LocalDateTime now = at(16, 14, 0);

        Meal atMidnight = record(at(16, 0, 0), now);
        Meal atNow = record(now, now);

        assertThat(atMidnight.getEatenAt()).isEqualTo(at(16, 0, 0));
        assertThat(atNow.getEatenAt()).isEqualTo(now);
        assertThat(atNow.getCreatedAt()).isEqualTo(now);
        assertThat(atNow.getUpdatedAt()).isEqualTo(now);
    }

    // T10
    @Test
    void 미래_시각은_기록되지_않는다() {
        assertError(
                () -> record(at(16, 15, 0), at(16, 14, 0)), ErrorCode.MEAL_EATEN_AT_OUT_OF_RANGE);
    }

    // T11
    @Test
    void 어제_시각은_기록되지_않는다() {
        assertError(
                () -> record(at(15, 23, 50), at(16, 0, 10)), ErrorCode.MEAL_EATEN_AT_OUT_OF_RANGE);
    }

    // T12
    @Test
    void 항목이_없으면_기록되지_않는다() {
        LocalDateTime now = at(16, 14, 0);

        assertError(
                () -> Meal.record(CLIENT_UUID, MEMBER_ID, now, MealType.LUNCH, List.of(), now),
                ErrorCode.MEAL_ITEM_REQUIRED);
    }

    // T13
    @Test
    void 식사_ID는_UUID여야_한다() {
        LocalDateTime now = at(16, 14, 0);

        assertError(
                () -> Meal.record("abc", MEMBER_ID, now, MealType.LUNCH, List.of(rice(210)), now),
                ErrorCode.INVALID_INPUT);
    }

    // T14
    @Test
    void 오늘_식사는_고칠_수_있다() {
        Meal meal = record(at(16, 12, 0), at(16, 12, 0));
        List<MealItem> items = List.of(rice(150), MealItem.unlisted("할머니 손만두"));

        meal.change(at(16, 18, 30), MealType.DINNER, items, at(16, 20, 0));

        assertThat(meal.getEatenAt()).isEqualTo(at(16, 18, 30));
        assertThat(meal.getMealType()).isEqualTo(MealType.DINNER);
        assertThat(meal.getItems()).containsExactlyElementsOf(items);
        assertThat(meal.getUpdatedAt()).isEqualTo(at(16, 20, 0));
        assertThat(meal.getCreatedAt()).isEqualTo(at(16, 12, 0));
    }

    // T15
    @Test
    void 지난_날짜_식사는_고칠_수_없다() {
        Meal meal = record(at(15, 12, 0), at(15, 12, 0));

        assertError(
                () -> meal.change(at(16, 0, 1), MealType.SNACK, List.of(rice(100)), at(16, 0, 1)),
                ErrorCode.MEAL_PAST_DAY_LOCKED);
        assertThat(meal.getEatenAt()).isEqualTo(at(15, 12, 0));
        assertThat(meal.getMealType()).isEqualTo(MealType.LUNCH);
        assertThat(meal.getItems()).containsExactly(rice(210));
    }

    // T16
    @Test
    void 오늘_식사를_어제로_옮길_수_없다() {
        Meal meal = record(at(16, 12, 0), at(16, 12, 0));

        assertError(
                () ->
                        meal.change(
                                at(15, 21, 0), MealType.DINNER, List.of(rice(210)), at(16, 20, 0)),
                ErrorCode.MEAL_EATEN_AT_OUT_OF_RANGE);
    }

    // T17
    @Test
    void 지운_식사는_고칠_수_없다() {
        Meal meal = record(at(16, 12, 0), at(16, 12, 0));
        meal.delete(at(16, 13, 0));

        assertError(
                () -> meal.change(at(16, 12, 0), MealType.LUNCH, List.of(rice(100)), at(16, 14, 0)),
                ErrorCode.MEAL_ALREADY_DELETED);
    }

    // T18
    @Test
    void 오늘_식사를_지우면_삭제_시각이_남는다() {
        Meal meal = record(at(16, 12, 0), at(16, 12, 0));

        meal.delete(at(16, 20, 0));

        assertThat(meal.isDeleted()).isTrue();
        assertThat(meal.getDeletedAt()).isEqualTo(at(16, 20, 0));
    }

    // T19
    @Test
    void 지운_식사를_다시_지우면_그대로다() {
        Meal meal = record(at(16, 12, 0), at(16, 12, 0));
        meal.delete(at(16, 20, 0));

        meal.delete(at(16, 21, 0));

        assertThat(meal.getDeletedAt()).isEqualTo(at(16, 20, 0));
    }

    // T20
    @Test
    void 지난_날짜_식사는_지울_수_없다() {
        Meal meal = record(at(15, 12, 0), at(15, 12, 0));

        assertError(() -> meal.delete(at(16, 0, 1)), ErrorCode.MEAL_PAST_DAY_LOCKED);
        assertThat(meal.isDeleted()).isFalse();
    }

    // T21
    @Test
    void 목록에_없는_음식은_합계를_늘리지_않는다() {
        LocalDateTime now = at(16, 14, 0);
        Meal meal =
                Meal.record(
                        CLIENT_UUID,
                        MEMBER_ID,
                        now,
                        MealType.LUNCH,
                        List.of(rice(210), MealItem.unlisted("할머니 손만두")),
                        now);

        assertThat(meal.totalNutrition().kcal()).isEqualTo(new BigDecimal("273"));
    }

    // T31
    @Test
    void 합계는_반올림한_항목_값을_더한다() {
        LocalDateTime now = at(16, 14, 0);
        MealItem item =
                MealItem.ofFood(9L, "닭가슴살", per100g("125.5", "0", "0", "0"), new FoodAmount(80));
        Meal meal =
                Meal.record(CLIENT_UUID, MEMBER_ID, now, MealType.LUNCH, List.of(item, item), now);

        assertThat(item.nutrition().kcal()).isEqualTo(new BigDecimal("100"));
        assertThat(meal.totalNutrition().kcal()).isEqualTo(new BigDecimal("200"));
    }

    // T25
    @Test
    void 전날_지운_식사를_다시_지우면_그대로다() {
        Meal meal = record(at(15, 12, 0), at(15, 12, 0));
        meal.delete(at(15, 20, 0));

        meal.delete(at(16, 0, 1));

        assertThat(meal.getDeletedAt()).isEqualTo(at(15, 20, 0));
    }

    // T26
    @Test
    void 전날_지운_식사를_고치면_이미_지운_식사다() {
        Meal meal = record(at(15, 12, 0), at(15, 12, 0));
        meal.delete(at(15, 20, 0));

        assertError(
                () -> meal.change(at(16, 0, 0), MealType.SNACK, List.of(rice(100)), at(16, 0, 1)),
                ErrorCode.MEAL_ALREADY_DELETED);
    }

    static Meal record(LocalDateTime eatenAt, LocalDateTime now) {
        return Meal.record(
                CLIENT_UUID, MEMBER_ID, eatenAt, MealType.LUNCH, List.of(rice(210)), now);
    }

    static LocalDateTime at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 10, day, hour, minute);
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(expected);
    }
}
