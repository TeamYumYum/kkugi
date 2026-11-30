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
import org.springframework.test.util.ReflectionTestUtils;

class MealTest {

    static final String CLIENT_UUID = "3f2b8c1e-9d4a-4f6b-8e2c-1a7d5b9c0e34";
    static final long MEMBER_ID = 1L;

    @Test
    void 카드_기록은_음식과_시각을_고쳐도_표시를_유지한다() {
        LocalDateTime now = at(16, 14, 0);
        Meal meal =
                Meal.record(
                        CLIENT_UUID,
                        MEMBER_ID,
                        1,
                        at(16, 11, 0),
                        MealType.LUNCH,
                        List.of(MealItem.unlisted("만두")),
                        null,
                        now,
                        true);
        meal.change(at(16, 12, 0), MealType.SNACK, List.of(MealItem.unlisted("김밥")), now);
        assertThat(meal.isFromLastMealCard()).isTrue();
    }

    @Test
    void 기존_기록_호출은_카드_표시가_false다() {
        assertThat(record(at(16, 11, 0), at(16, 14, 0)).isFromLastMealCard()).isFalse();
    }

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
                () -> record(at(16, 15, 0), at(16, 14, 0)), MealException.EatenAtOutOfRange.class);
    }

    // T11
    @Test
    void 어제_시각은_기록되지_않는다() {
        assertError(
                () -> record(at(15, 23, 50), at(16, 0, 10)), MealException.EatenAtOutOfRange.class);
    }

    // T12
    @Test
    void 항목이_없으면_기록되지_않는다() {
        LocalDateTime now = at(16, 14, 0);

        assertError(
                () -> Meal.record(CLIENT_UUID, MEMBER_ID, 1, now, MealType.LUNCH, List.of(), now),
                MealException.ItemRequired.class);
    }

    // T13
    @Test
    void 식사_ID는_UUID여야_한다() {
        LocalDateTime now = at(16, 14, 0);

        assertError(
                () ->
                        Meal.record(
                                "abc", MEMBER_ID, 1, now, MealType.LUNCH, List.of(rice(210)), now),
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
                MealException.PastDayLocked.class);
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
                MealException.EatenAtOutOfRange.class);
    }

    // T17
    @Test
    void 지운_식사는_고칠_수_없다() {
        Meal meal = record(at(16, 12, 0), at(16, 12, 0));
        meal.delete(at(16, 13, 0));

        assertError(
                () -> meal.change(at(16, 12, 0), MealType.LUNCH, List.of(rice(100)), at(16, 14, 0)),
                MealException.AlreadyDeleted.class);
    }

    @Test
    void 지운_식사의_재전송은_순번과_관계없이_거절된다() {
        LocalDateTime now = at(16, 13, 0);
        List<MealItem> items = List.of(rice(210));
        Meal same = record(at(16, 12, 0), at(16, 12, 0));
        same.delete(now);
        Meal lower = revision2(items, now);
        lower.delete(now);
        Meal higher = record(at(16, 12, 0), at(16, 12, 0));
        higher.delete(now);

        assertError(
                () -> same.resubmit(MEMBER_ID, 1, at(16, 12, 0), MealType.LUNCH, items, now),
                MealException.AlreadyDeleted.class);
        assertError(
                () -> lower.resubmit(MEMBER_ID, 1, at(16, 12, 0), MealType.LUNCH, items, now),
                MealException.AlreadyDeleted.class);
        assertError(
                () -> higher.resubmit(MEMBER_ID, 2, at(16, 12, 30), MealType.SNACK, items, now),
                MealException.AlreadyDeleted.class);
        assertThat(same.isDeleted()).isTrue();
        assertThat(lower.isDeleted()).isTrue();
        assertThat(higher.isDeleted()).isTrue();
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

        assertError(() -> meal.delete(at(16, 0, 1)), MealException.PastDayLocked.class);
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
                        1,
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
                Meal.record(
                        CLIENT_UUID, MEMBER_ID, 1, now, MealType.LUNCH, List.of(item, item), now);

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
                MealException.AlreadyDeleted.class);
    }

    // 플랜 S15P31E101-151 T16. 같은 UUID의 저장은 저장 순번으로 처리하고, 예외가 나면 내용과 순번이 그대로다
    @Test
    void 같은_UUID의_저장을_순번으로_처리한다() {
        LocalDateTime now = at(16, 13, 0);
        LocalDateTime noon = at(16, 12, 0);
        List<MealItem> dumpling = List.of(MealItem.unlisted("만두"));
        List<MealItem> gimbap = List.of(MealItem.unlisted("김밥"));

        // (a) 다른 회원
        Meal a = revision2(dumpling, now);
        assertError(
                () -> a.resubmit(2L, 2, noon, MealType.LUNCH, dumpling, now),
                MealException.ClientUuidConflict.class);
        assertUnchanged(a, 2, dumpling);

        // (b) 낮은 순번은 내용이 달라도 적용하지 않는다
        Meal b = revision2(dumpling, now);
        b.resubmit(MEMBER_ID, 1, at(16, 12, 30), MealType.DINNER, gimbap, now);
        assertUnchanged(b, 2, dumpling);

        // (c) 같은 순번, 이름 공백과 나노초만 다른 같은 내용
        Meal c = revision2(dumpling, now);
        c.resubmit(
                MEMBER_ID,
                2,
                noon.plusNanos(999),
                MealType.LUNCH,
                List.of(MealItem.unlisted(" 만두 ")),
                now);
        assertUnchanged(c, 2, dumpling);

        // (d) 같은 순번, 다른 이름
        Meal d = revision2(dumpling, now);
        assertError(
                () -> d.resubmit(MEMBER_ID, 2, noon, MealType.LUNCH, gimbap, now),
                MealException.ClientRevisionConflict.class);
        assertUnchanged(d, 2, dumpling);

        // (e) 높은 순번은 고치고 순번을 올린다
        Meal e = revision2(dumpling, now);
        e.resubmit(MEMBER_ID, 3, at(16, 12, 30), MealType.DINNER, gimbap, at(16, 13, 5));
        assertThat(e.getClientRevision()).isEqualTo(3);
        assertThat(e.getItems()).containsExactlyElementsOf(gimbap);
        assertThat(e.getMealType()).isEqualTo(MealType.DINNER);
        assertThat(e.getEatenAt()).isEqualTo(at(16, 12, 30));

        // (f) 높은 순번이어도 지난 날짜의 식사는 고치지 않는다
        Meal f = revision2(dumpling, now);
        assertError(
                () -> f.resubmit(MEMBER_ID, 3, at(17, 0, 1), MealType.SNACK, gimbap, at(17, 0, 5)),
                MealException.PastDayLocked.class);
        assertUnchanged(f, 2, dumpling);

        // (g) 높은 순번의 미래 시각
        Meal g = revision2(dumpling, now);
        assertError(
                () -> g.resubmit(MEMBER_ID, 3, at(16, 13, 1), MealType.LUNCH, gimbap, now),
                MealException.EatenAtOutOfRange.class);
        assertUnchanged(g, 2, dumpling);
    }

    // 플랜 S15P31E101-151 T17
    @Test
    void 순번은_1_이상이고_시각은_마이크로초까지_보관한다() {
        LocalDateTime now = at(16, 13, 0);
        List<MealItem> dumpling = List.of(MealItem.unlisted("만두"));

        assertError(
                () ->
                        Meal.record(
                                CLIENT_UUID,
                                MEMBER_ID,
                                0,
                                at(16, 12, 0),
                                MealType.LUNCH,
                                dumpling,
                                now),
                ErrorCode.INVALID_INPUT);

        Meal meal =
                Meal.record(
                        CLIENT_UUID,
                        MEMBER_ID,
                        1,
                        at(16, 12, 30).plusNanos(123_456_700),
                        MealType.LUNCH,
                        dumpling,
                        now);
        assertThat(meal.getEatenAt()).isEqualTo(at(16, 12, 30).plusNanos(123_456_000));
        assertThat(meal.getClientRevision()).isEqualTo(1);

        assertError(
                () -> meal.resubmit(MEMBER_ID, 0, at(16, 12, 0), MealType.LUNCH, dumpling, now),
                ErrorCode.INVALID_INPUT);
        assertThat(meal.getClientRevision()).isEqualTo(1);
    }

    // 플랜 S15P31E101-283 T15. 탈퇴로 회원 ID가 지워진 식사는 누구의 것도 아니다. NPE 없이 UUID 충돌로 거절하고 그대로다
    @Test
    void resubmit_회원_ID가_없는_식사는_UUID_충돌이다() {
        Meal meal = revision2(List.of(MealItem.unlisted("만두")), at(16, 13, 0));
        ReflectionTestUtils.setField(meal, "memberId", null);

        assertThat(meal.isOwnedBy(MEMBER_ID)).isFalse();
        assertError(
                () ->
                        meal.resubmit(
                                MEMBER_ID,
                                3,
                                at(16, 12, 0),
                                MealType.LUNCH,
                                List.of(MealItem.unlisted("김밥")),
                                at(16, 13, 1)),
                MealException.ClientUuidConflict.class);
        assertThat(meal.getMemberId()).isNull();
        assertThat(meal.getClientRevision()).isEqualTo(2);
        assertThat(meal.getItems()).containsExactly(MealItem.unlisted("만두"));
    }

    private static Meal revision2(List<MealItem> items, LocalDateTime now) {
        return Meal.record(CLIENT_UUID, MEMBER_ID, 2, at(16, 12, 0), MealType.LUNCH, items, now);
    }

    private static void assertUnchanged(Meal meal, int revision, List<MealItem> items) {
        assertThat(meal.getClientRevision()).isEqualTo(revision);
        assertThat(meal.getItems()).containsExactlyElementsOf(items);
        assertThat(meal.getMealType()).isEqualTo(MealType.LUNCH);
        assertThat(meal.getEatenAt()).isEqualTo(at(16, 12, 0));
        assertThat(meal.getMemberId()).isEqualTo(MEMBER_ID);
    }

    static Meal record(LocalDateTime eatenAt, LocalDateTime now) {
        return Meal.record(
                CLIENT_UUID, MEMBER_ID, 1, eatenAt, MealType.LUNCH, List.of(rice(210)), now);
    }

    static LocalDateTime at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 10, day, hour, minute);
    }

    static void assertError(ThrowingCallable call, Class<? extends MealException> expected) {
        assertThatThrownBy(call).isExactlyInstanceOf(expected);
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(expected);
    }
}
