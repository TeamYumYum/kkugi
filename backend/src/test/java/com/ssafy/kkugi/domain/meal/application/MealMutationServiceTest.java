package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

// 플랜 T16~T18. 당일 판단 시각, 오프셋 시각 변환, 동시 변경 재시도를 고정 시계로 확인한다.
class MealMutationServiceTest {

    private static final long MEMBER_ID = 1L;
    private static final long MEAL_ID = 5L;
    private static final String CLIENT_UUID = "3f2b8c1e-9d4a-4f6b-8e2c-1a7d5b9c0e34";

    private final MealRepository repository = mock(MealRepository.class);

    // T16
    @Test
    void 자정을_넘겨_받은_명령은_전날_식사를_고치거나_지우지_못한다() {
        Meal meal = recorded(LocalDateTime.of(2026, 10, 15, 23, 59));
        given(repository.findOwnForUpdate(MEAL_ID, MEMBER_ID)).willReturn(Optional.of(meal));
        // 10/16 00:00:30 한국 시간
        MealMutationService service = serviceAt("2026-10-15T15:00:30Z");

        assertError(
                () -> service.change(command(OffsetDateTime.parse("2026-10-16T00:00:10+09:00"))),
                MealException.PastDayLocked.class);
        assertError(
                () -> service.delete(MEMBER_ID, MEAL_ID, 0L), MealException.PastDayLocked.class);
        assertThat(meal.isDeleted()).isFalse();
        assertThat(meal.getItems()).hasSize(1);
    }

    // T17
    @Test
    void 오프셋_시각을_같은_순간의_한국_시간으로_바꿔_고친다() {
        Meal meal = recorded(LocalDateTime.of(2026, 10, 16, 8, 0));
        ReflectionTestUtils.setField(meal, "id", MEAL_ID);
        given(repository.findOwnForUpdate(MEAL_ID, MEMBER_ID)).willReturn(Optional.of(meal));
        // 10/16 12:00 한국 시간
        MealMutationService service = serviceAt("2026-10-16T03:00:00Z");

        ChangedMeal changed = service.change(command(OffsetDateTime.parse("2026-10-16T02:30:00Z")));

        assertThat(changed.eatenAt()).isEqualTo(LocalDateTime.of(2026, 10, 16, 11, 30));
        assertThat(changed.mealType()).isEqualTo(MealType.SNACK);
        assertThat(changed.items()).containsExactly(MealItem.unlisted("할머니 손만두"));
    }

    // T18
    @Test
    void 동시_변경으로_실패하면_새_트랜잭션으로_다시_쓴다() {
        MealMutationWriter writer = mock(MealMutationWriter.class);
        ChangedMeal changed =
                new ChangedMeal(
                        MEAL_ID,
                        CLIENT_UUID,
                        0L,
                        LocalDateTime.of(2026, 10, 16, 11, 30),
                        MealType.SNACK,
                        List.of(MealItem.unlisted("할머니 손만두")),
                        MealItem.unlisted("할머니 손만두").nutrition());
        given(writer.change(anyLong(), anyLong(), any(), any(), any(), any(), anyLong(), any()))
                .willThrow(conflict())
                .willReturn(changed);
        MealMutationService service =
                new MealMutationService(writer, clockAt("2026-10-16T03:00:00Z"));

        assertThat(service.change(command(OffsetDateTime.parse("2026-10-16T11:30:00+09:00"))))
                .isEqualTo(changed);
        verify(writer, times(2))
                .change(anyLong(), anyLong(), any(), any(), any(), any(), anyLong(), any());
    }

    // T18. 재시도가 모두 실패해도 500이 아니라 기존 공통 코드 409 CONFLICT로 알린다
    @Test
    void 동시_변경_실패가_계속되면_세_번_뒤에_충돌로_알린다() {
        MealMutationWriter writer = mock(MealMutationWriter.class);
        willThrow(conflict())
                .given(writer)
                .delete(eq(MEMBER_ID), eq(MEAL_ID), any(), anyLong(), any());
        MealMutationService service =
                new MealMutationService(writer, clockAt("2026-10-16T03:00:00Z"));

        assertThatThrownBy(() -> service.delete(MEMBER_ID, MEAL_ID, 0L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.CONFLICT);
        verify(writer, times(MealMutationService.MAX_ATTEMPTS))
                .delete(eq(MEMBER_ID), eq(MEAL_ID), any(), anyLong(), any());
    }

    // T18
    @Test
    void 업무_규칙_위반은_다시_쓰지_않는다() {
        MealMutationWriter writer = mock(MealMutationWriter.class);
        willThrow(new MealException.PastDayLocked())
                .given(writer)
                .delete(eq(MEMBER_ID), eq(MEAL_ID), any(), anyLong(), any());
        MealMutationService service =
                new MealMutationService(writer, clockAt("2026-10-16T03:00:00Z"));

        assertError(
                () -> service.delete(MEMBER_ID, MEAL_ID, 0L), MealException.PastDayLocked.class);
        verify(writer, times(1)).delete(eq(MEMBER_ID), eq(MEAL_ID), any(), anyLong(), any());
    }

    // S15P31E101-656 T14. 새 음식 ID는 그 회원이 쓸 수 있는 음식에서만 읽는다. 다른 회원의 개인 음식은 결과에 없어 거절된다
    @Test
    void 다른_회원의_개인_음식으로_고치지_못한다() {
        Meal meal = recorded(LocalDateTime.of(2026, 10, 16, 8, 0));
        given(repository.findOwnForUpdate(MEAL_ID, MEMBER_ID)).willReturn(Optional.of(meal));
        FoodRepository foods = mock(FoodRepository.class);
        given(foods.findUsableByIdIn(java.util.Set.of(99L), MEMBER_ID)).willReturn(List.of());
        MealMutationService service =
                new MealMutationService(
                        new MealMutationWriter(
                                repository,
                                foods,
                                mock(MealPhotoLookup.class),
                                mock(DurableEventPublisher.class),
                                mock(EntityManager.class),
                                mock(MealIdempotencyService.class)),
                        clockAt("2026-10-16T03:00:00Z"));

        assertThatThrownBy(
                        () ->
                                service.change(
                                        new MealChangeCommand(
                                                MEMBER_ID,
                                                MEAL_ID,
                                                OffsetDateTime.parse("2026-10-16T12:00:00+09:00"),
                                                MealType.LUNCH,
                                                List.of(new MealItemCommand(99L, 200, null)),
                                                0L)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        verify(foods).findUsableByIdIn(java.util.Set.of(99L), MEMBER_ID);
        assertThat(meal.getItems()).extracting(MealItem::getFoodId).containsExactly(7L);
    }

    private MealMutationService serviceAt(String instant) {
        return new MealMutationService(
                new MealMutationWriter(
                        repository,
                        mock(FoodRepository.class),
                        mock(MealPhotoLookup.class),
                        mock(DurableEventPublisher.class),
                        mock(EntityManager.class),
                        mock(MealIdempotencyService.class)),
                clockAt(instant));
    }

    private static MealClock clockAt(String instant) {
        return new MealClock(Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    private static MealChangeCommand command(OffsetDateTime eatenAt) {
        return new MealChangeCommand(
                MEMBER_ID,
                MEAL_ID,
                eatenAt,
                MealType.SNACK,
                List.of(new MealItemCommand(null, null, "할머니 손만두")),
                0L);
    }

    private static Meal recorded(LocalDateTime eatenAt) {
        MealItem rice =
                MealItem.ofFood(
                        7L,
                        "쌀밥",
                        new NutritionPer100g(
                                new BigDecimal("130"),
                                new BigDecimal("28.1"),
                                new BigDecimal("2.5"),
                                new BigDecimal("0.3")),
                        new FoodAmount(210));
        return Meal.record(
                CLIENT_UUID, MEMBER_ID, 1, eatenAt, MealType.LUNCH, List.of(rice), eatenAt);
    }

    private static ObjectOptimisticLockingFailureException conflict() {
        return new ObjectOptimisticLockingFailureException(Meal.class, MEAL_ID);
    }

    private static void assertError(
            ThrowingCallable call, Class<? extends MealException> expected) {
        assertThatThrownBy(call).isInstanceOf(expected);
    }
}
