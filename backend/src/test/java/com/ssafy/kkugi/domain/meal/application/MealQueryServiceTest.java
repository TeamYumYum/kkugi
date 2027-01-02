package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 서비스를 트랜잭션 밖에서 불러, 돌려받은 읽기 값이 지연 로딩 없이 쓰이는지 함께 본다(open-in-view가 꺼져 있다).
@SpringBootTest
class MealQueryServiceTest {

    private static final long MEMBER_ID = 9101L;
    private static final LocalDate DAY = LocalDate.of(2026, 10, 16);

    @Autowired private MealQueryService service;
    @Autowired private MealRepository mealRepository;
    @Autowired private MealPhotoLookup mealPhotoLookup;
    @Autowired private EntityManager entityManager;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void 카드_식사는_먹은_날짜와_회원으로_찾고_삭제하면_제외한다() {
        Meal today = saveCard(DAY.atTime(0, 0));
        saveCard(DAY.plusDays(1).atStartOfDay());
        assertThat(service.hasLastMealCardMeal(MEMBER_ID, DAY)).isTrue();
        assertThat(service.hasLastMealCardMeal(MEMBER_ID, DAY.plusDays(1))).isTrue();
        assertThat(service.hasLastMealCardMeal(MEMBER_ID, DAY.minusDays(1))).isFalse();
        assertThat(service.hasLastMealCardMeal(MEMBER_ID + 1, DAY)).isFalse();
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            Meal meal =
                                    mealRepository
                                            .findActiveByIdAndMemberId(today.getId(), MEMBER_ID)
                                            .orElseThrow();
                            meal.delete(DAY.atTime(13, 0));
                            mealRepository.saveAndFlush(meal);
                        });
        assertThat(service.hasLastMealCardMeal(MEMBER_ID, DAY)).isFalse();
    }

    private Meal saveCard(LocalDateTime eatenAt) {
        return new TransactionTemplate(transactionManager)
                .execute(
                        status ->
                                mealRepository.saveAndFlush(
                                        Meal.record(
                                                UUID.randomUUID().toString(),
                                                MEMBER_ID,
                                                1,
                                                eatenAt,
                                                MealType.LUNCH,
                                                List.of(MealItem.unlisted("만두")),
                                                null,
                                                eatenAt,
                                                true)));
    }

    @AfterEach
    void cleanUp() {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            entityManager
                                    .createNativeQuery(
                                            "delete from meal_item where meal_id in"
                                                    + " (select id from meal where member_id = ?1)")
                                    .setParameter(1, MEMBER_ID)
                                    .executeUpdate();
                            entityManager
                                    .createNativeQuery("delete from meal where member_id = ?1")
                                    .setParameter(1, MEMBER_ID)
                                    .executeUpdate();
                        });
    }

    // T11
    @Test
    void 하루_합계는_반올림한_항목_값을_더하고_목록에_없는_음식은_0이다() {
        // 100g당 100.40kcal 음식 100g -> 항목은 100kcal. 두 식사의 정확한 합 200.80이 아니라 200이다
        save(at(8, 0), food("100.40", "5.30"));
        save(at(12, 30), food("100.40", "0.80"), MealItem.unlisted("할머니 손만두"));

        DailyMealsView daily = service.getDailyMeals(MEMBER_ID, DAY);

        assertThat(daily.date()).isEqualTo(DAY);
        assertThat(daily.meals()).hasSize(2);
        assertThat(daily.totalNutrition())
                .isEqualTo(
                        new Nutrition(
                                new BigDecimal("200"),
                                BigDecimal.ZERO,
                                new BigDecimal("6.1"),
                                BigDecimal.ZERO));
    }

    @Test
    void 누적_단백질은_지우지_않은_본인_식사의_항목별_반올림_값을_더한다() {
        assertThat(service.totalProteinG(MEMBER_ID)).isEqualByComparingTo("0");
        // 0.05g은 항목마다 0.1g으로 올린다. 정확한 합을 나중에 반올림하면 0.2가 아니라 0.1이다
        save(at(8, 0), food("100", "0.05"), food("100", "0.05"));
        save(at(12, 30), food("100", "5.30"), MealItem.unlisted("할머니 손만두"));
        Meal deleted = save(at(18, 0), food("100", "40"));
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            Meal meal =
                                    mealRepository
                                            .findActiveByIdAndMemberId(deleted.getId(), MEMBER_ID)
                                            .orElseThrow();
                            meal.delete(at(19, 0));
                            mealRepository.saveAndFlush(meal);
                        });

        assertThat(service.totalProteinG(MEMBER_ID)).isEqualByComparingTo("5.5");
        assertThat(service.totalProteinG(MEMBER_ID + 1)).isEqualByComparingTo("0");
    }

    // T12
    @Test
    void 트랜잭션_밖에서도_항목을_읽을_수_있다() {
        Meal saved = save(at(12, 30), food("130", "2.5"), MealItem.unlisted("할머니 손만두"));

        MealDetailView detail = service.getMeal(MEMBER_ID, saved.getId());
        DailyMealsView daily = service.getDailyMeals(MEMBER_ID, DAY);

        assertThat(detail.items())
                .extracting(MealItem::getFoodName)
                .containsExactly("음식", "할머니 손만두");
        assertThat(daily.meals().getFirst().items()).hasSize(2);
    }

    @Test
    void 하루_목록의_기준_시각은_서버의_한국_시각이다() {
        Clock clock = Clock.fixed(Instant.parse("2026-10-16T12:05:13Z"), MealQueryService.SEOUL);
        MealQueryService fixedClockService =
                new MealQueryService(mealRepository, mealPhotoLookup, clock);

        DailyMealsView daily =
                new TransactionTemplate(transactionManager)
                        .execute(status -> fixedClockService.getDailyMeals(MEMBER_ID, DAY));

        assertThat(daily.asOf()).isEqualTo(OffsetDateTime.parse("2026-10-16T21:05:13+09:00"));
    }

    @Test
    void 다른_회원의_식사는_찾지_못한다() {
        Meal saved = save(at(12, 30), food("130", "2.5"));

        assertThatThrownBy(() -> service.getMeal(MEMBER_ID + 1, saved.getId()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    // 플랜 S15P31E101-283 T12. 회원 ID가 지워진 식사는 원래 그 회원의 식사였어도 목록과 합계에 들어가지 않는다
    @Test
    void 회원_ID가_없는_식사는_하루_목록과_합계에_들어가지_않는다() {
        Meal kept = save(at(8, 0), food("100", "0"));
        Meal forgotten = save(at(12, 30), food("900", "0"));
        try {
            clearMemberId(forgotten);

            DailyMealsView daily = service.getDailyMeals(MEMBER_ID, DAY);

            assertThat(daily.meals()).extracting(MealDetailView::id).containsExactly(kept.getId());
            assertThat(daily.totalNutrition().kcal()).isEqualByComparingTo("100");
            assertThat(service.dailyIntakeKcal(MEMBER_ID, DAY)).isEqualTo(100);
        } finally {
            deleteMeal(forgotten);
        }
    }

    // 플랜 S15P31E101-283 T13
    @Test
    void 회원_ID가_없는_식사는_상세로_찾을_수_없다() {
        Meal forgotten = save(at(12, 30), food("130", "2.5"));
        try {
            clearMemberId(forgotten);

            assertThatThrownBy(() -> service.getMeal(MEMBER_ID, forgotten.getId()))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.NOT_FOUND);
        } finally {
            deleteMeal(forgotten);
        }
    }

    /** 탈퇴 처리가 회원 ID를 지운 상태를 만든다. H2에는 CHECK 제약이 없어 사진 없는 식사로도 만들 수 있다. */
    private void clearMemberId(Meal meal) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status ->
                                entityManager
                                        .createNativeQuery(
                                                "update meal set member_id = null where id = ?1")
                                        .setParameter(1, meal.getId())
                                        .executeUpdate());
    }

    private void deleteMeal(Meal meal) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            entityManager
                                    .createNativeQuery("delete from meal_item where meal_id = ?1")
                                    .setParameter(1, meal.getId())
                                    .executeUpdate();
                            entityManager
                                    .createNativeQuery("delete from meal where id = ?1")
                                    .setParameter(1, meal.getId())
                                    .executeUpdate();
                        });
    }

    @Test
    void 공개_섭취_칼로리는_반올림한_항목의_하루_합계와_같다() {
        save(at(8, 0), food("100.40", "0"), food("100.40", "0"));
        save(at(12, 30), food("100.50", "0"), MealItem.unlisted("이름만 기록"));

        int intake = service.dailyIntakeKcal(MEMBER_ID, DAY);

        assertThat(intake).isEqualTo(301);
        assertThat(service.getDailyMeals(MEMBER_ID, DAY).totalNutrition().kcal())
                .isEqualByComparingTo(BigDecimal.valueOf(intake));
    }

    @Test
    void 공개_섭취_칼로리는_한국_날짜와_회원과_삭제_조건을_지킨다() {
        save(DAY.minusDays(1).atTime(23, 59, 59, 999999000), food("900", "0"));
        save(DAY.atStartOfDay(), food("100", "0"));
        save(DAY.atTime(23, 59, 59, 999999000), food("200", "0"));
        save(DAY.plusDays(1).atStartOfDay(), food("800", "0"));
        Meal deleted = save(at(12, 0), food("700", "0"));
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status ->
                                entityManager
                                        .createNativeQuery(
                                                "update meal set deleted_at = ?1 where id = ?2")
                                        .setParameter(1, at(13, 0))
                                        .setParameter(2, deleted.getId())
                                        .executeUpdate());

        assertThat(service.dailyIntakeKcal(MEMBER_ID, DAY)).isEqualTo(300);
        assertThat(service.dailyIntakeKcal(MEMBER_ID + 1, DAY)).isZero();
    }

    @Test
    void 공개_섭취_칼로리는_기록이_없으면_0이다() {
        assertThat(service.dailyIntakeKcal(MEMBER_ID, DAY)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0999-12-31", "9999-12-31"})
    void 공개_섭취_칼로리도_조회_날짜_범위를_검사한다(String date) {
        assertThatThrownBy(() -> service.dailyIntakeKcal(MEMBER_ID, LocalDate.parse(date)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    // S15P31E101-460 T1
    @Test
    void 기간_영양소_합계는_날짜마다_하나씩이고_기록이_없는_날은_0이다() {
        LocalDate from = DAY;
        LocalDate to = DAY.plusDays(6);
        save(at(8, 0), food("100.40", "5.30"));
        save(at(12, 30), food("100", "2"), MealItem.unlisted("이름만 기록"));
        save(DAY.plusDays(2).atTime(19, 0), food("300", "10"));

        List<DailyNutritionView> days = service.dailyNutritionTotals(MEMBER_ID, from, to);

        assertThat(days).hasSize(7);
        assertThat(days.getFirst())
                .isEqualTo(
                        new DailyNutritionView(
                                DAY,
                                2,
                                200,
                                new BigDecimal("0.0"),
                                new BigDecimal("7.3"),
                                new BigDecimal("0.0")));
        assertThat(days.get(1).mealCount()).isZero();
        assertThat(days.get(1).kcal()).isZero();
        assertThat(days.get(2).mealCount()).isEqualTo(1);
        assertThat(days.get(2).kcal()).isEqualTo(300);
        assertThat(days.getFirst().kcal())
                .isEqualTo(
                        service.getDailyMeals(MEMBER_ID, DAY)
                                .totalNutrition()
                                .kcal()
                                .intValueExact());
    }

    // S15P31E101-460 T2
    @Test
    void 기간_영양소_합계는_지운_식사와_다른_회원과_기간_밖을_빼다() {
        save(DAY.minusDays(1).atTime(23, 59, 59, 999999000), food("900", "0"));
        save(DAY.atStartOfDay(), food("100", "0"));
        save(DAY.plusDays(1).atStartOfDay(), food("800", "0"));
        Meal deleted = save(at(12, 0), food("700", "0"));
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status ->
                                entityManager
                                        .createNativeQuery(
                                                "update meal set deleted_at = ?1 where id = ?2")
                                        .setParameter(1, at(13, 0))
                                        .setParameter(2, deleted.getId())
                                        .executeUpdate());

        List<DailyNutritionView> days = service.dailyNutritionTotals(MEMBER_ID, DAY, DAY);

        assertThat(days)
                .singleElement()
                .satisfies(
                        day -> {
                            assertThat(day.mealCount()).isEqualTo(1);
                            assertThat(day.kcal()).isEqualTo(100);
                        });
        assertThat(service.dailyNutritionTotals(MEMBER_ID + 1, DAY, DAY).getFirst().mealCount())
                .isZero();
        assertThatThrownBy(() -> service.dailyNutritionTotals(MEMBER_ID, DAY, DAY.minusDays(1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void hasMealEatenAtOrAfter_boundary() {
        save(at(16, 59), macroFood());
        assertThat(service.hasMealEatenAtOrAfter(MEMBER_ID, at(17, 0))).isFalse();
        save(at(17, 0), macroFood());
        assertThat(service.hasMealEatenAtOrAfter(MEMBER_ID, at(17, 0))).isTrue();
        assertThat(service.hasMealEatenAtOrAfter(MEMBER_ID + 1, at(17, 0))).isFalse();
    }

    @Test
    void hasMealEatenAtOrAfter_ignoresDeletedAndNextDay() {
        markDeleted(save(at(17, 30), macroFood()));
        save(DAY.plusDays(1).atTime(8, 0), macroFood());
        assertThat(service.hasMealEatenAtOrAfter(MEMBER_ID, at(17, 0))).isFalse();
    }

    @Test
    void 저장한_식사의_단백질을_합산한다() {
        save(at(8, 0), food("100", "5.34"), MealItem.unlisted("목록 밖 음식"));
        save(DAY.minusYears(2).atTime(12, 0), food("100", "0.84"));
        markDeleted(save(at(13, 0), food("100", "50")));

        assertThat(service.totalProteinG(MEMBER_ID)).isEqualByComparingTo("6.1");
        assertThat(service.totalProteinG(MEMBER_ID + 1)).isZero();
    }

    @Test
    void 식사가_없으면_단백질이_0이다() {
        assertThat(service.totalProteinG(MEMBER_ID)).isZero();
    }

    private void markDeleted(Meal meal) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status ->
                                entityManager
                                        .createNativeQuery(
                                                "update meal set deleted_at = ?1 where id = ?2")
                                        .setParameter(1, at(18, 0))
                                        .setParameter(2, meal.getId())
                                        .executeUpdate());
    }

    private static MealItem macroFood() {
        return MealItem.ofFood(
                1L,
                "음식",
                new NutritionPer100g(
                        new BigDecimal("100.50"),
                        new BigDecimal("2.34"),
                        new BigDecimal("3.44"),
                        new BigDecimal("4.54")),
                new FoodAmount(100));
    }

    // 조회용 식사는 첫 저장 순번 1로 만든다.
    private Meal save(LocalDateTime eatenAt, MealItem... items) {
        return new TransactionTemplate(transactionManager)
                .execute(
                        status ->
                                mealRepository.save(
                                        Meal.record(
                                                UUID.randomUUID().toString(),
                                                MEMBER_ID,
                                                1,
                                                eatenAt,
                                                MealType.SNACK,
                                                List.of(items),
                                                eatenAt)));
    }

    private static MealItem food(String kcalPer100g, String proteinPer100g) {
        return MealItem.ofFood(
                1L,
                "음식",
                new NutritionPer100g(
                        new BigDecimal(kcalPer100g),
                        BigDecimal.ZERO,
                        new BigDecimal(proteinPer100g),
                        BigDecimal.ZERO),
                new FoodAmount(100));
    }

    private static LocalDateTime at(int hour, int minute) {
        return DAY.atTime(hour, minute);
    }
}
