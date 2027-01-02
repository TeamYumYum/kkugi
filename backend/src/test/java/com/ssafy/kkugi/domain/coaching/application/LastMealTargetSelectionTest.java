package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.LastMealBasis;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendation;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationItemRepository;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationRepository;
import com.ssafy.kkugi.domain.coaching.model.MacroRatio;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.meal.application.FoodNutritionQueryService;
import com.ssafy.kkugi.domain.meal.application.LastMealFoodView;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 추천 배치의 대상 선정을 실제 저장소와 식사 기록으로 확인한다. 판정은 회원별 조회와 같고 쿼리 수는 회원 수에 비례하지 않는다. */
@SpringBootTest
class LastMealTargetSelectionTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 17);
    private static final int TARGET = 2000;

    @Autowired private LastMealBatch batch;
    @Autowired private CoachingPlanRepository plans;
    @Autowired private DailyGoalRepository goals;
    @Autowired private LastMealRecommendationRepository recommendations;
    @Autowired private LastMealRecommendationItemRepository items;
    @Autowired private MealRepository meals;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @MockitoSpyBean private MealQueryService mealQueries;
    @MockitoBean private FoodNutritionQueryService foods;
    @MockitoBean private LastMealSuggester suggester;
    @MockitoBean private LastMealNotifier notifier;
    @MockitoBean private CoachingToday today;

    /** 테스트마다 새 회원을 쓴다. 식사 저장소에는 전체 삭제가 없다. */
    private static long nextMember = 20_270_102_000L;

    @BeforeEach
    void setUp() {
        clean();
        when(today.get()).thenReturn(DAY);
        when(today.now()).thenReturn(DAY.atTime(18, 0).atOffset(ZoneOffset.ofHours(9)));
        when(foods.findActiveFoodsBySourceIds(anyCollection()))
                .thenReturn(
                        List.of(
                                new LastMealFoodView(
                                        10L,
                                        "D101-004160000-0001",
                                        "추천 음식",
                                        new BigDecimal("200"),
                                        new BigDecimal("200"),
                                        new BigDecimal("150"),
                                        new BigDecimal("70"),
                                        100,
                                        true)));
        when(suggester.suggest(any())).thenReturn(new LastMealSuggester.Suggested("1", "test"));
    }

    @AfterEach
    void clean() {
        items.deleteAll();
        recommendations.deleteAll();
        goals.deleteAll();
        plans.deleteAll();
    }

    @Test
    void 만들_수_있는_회원에게만_추천이_생긴다() {
        long target = member();
        eat(target, "08:00", 1600);
        long goalMet = member();
        eat(goalMet, "08:00", 1800);
        long atLimit = member();
        eat(atLimit, "08:00", 1000);
        long noMeal = member();
        long evening = member();
        eat(evening, "08:00", 1000);
        eat(evening, "18:00", 600);
        long overLimit = member();
        eat(overLimit, "08:00", 999);
        long alreadyDone = member();
        eat(alreadyDone, "08:00", 1600);
        recommend(alreadyDone, DAY);
        long doneYesterday = member();
        eat(doneYesterday, "08:00", 1600);
        recommend(doneYesterday, DAY.minusDays(1));
        long notStarted = plan(DAY.plusDays(1)).getMemberId();
        eat(notStarted, "08:00", 1600);

        batch.run();

        assertThat(recommended())
                .containsExactlyInAnyOrder(target, goalMet, atLimit, alreadyDone, doneYesterday)
                .doesNotContain(noMeal, evening, overLimit, notStarted);
    }

    @Test
    void 지운_식사와_다른_날_식사는_세지_않고_기준_시각부터는_저녁으로_본다() {
        long deletedOnly = member();
        delete(eat(deletedOnly, "08:00", 1600));
        long deletedEvening = member();
        eat(deletedEvening, "08:00", 1600);
        delete(eat(deletedEvening, "17:30", 100));
        long justBefore = member();
        eat(justBefore, "16:59:59", 1600);
        long atStart = member();
        eat(atStart, "17:00", 1600);
        long midnight = member();
        eat(midnight, "00:00", 1600);
        long otherDays = member();
        eatAt(otherDays, DAY.minusDays(1).atTime(23, 59, 59), 1600);
        eatAt(otherDays, DAY.plusDays(1).atStartOfDay(), 1600);

        batch.run();

        assertThat(recommended()).containsExactlyInAnyOrder(deletedEvening, justBefore, midnight);
    }

    @Test
    void 하루_목표가_없는_회원은_목표를_만들고_추천한다() {
        CoachingPlan plan = plan(DAY);
        eat(plan.getMemberId(), "08:00", 1600);

        batch.run();

        assertThat(goals.findByMemberIdAndGoalDate(plan.getMemberId(), DAY)).isPresent();
        assertThat(recommended()).containsExactly(plan.getMemberId());
    }

    /** 배치는 추천하지 않는 회원의 하루 목표도 만든다. 그 목표는 만든 시점의 계획 값으로 고정된다. */
    @Test
    void 하루_목표가_없으면_추천_대상이_아니어도_목표는_만든다() {
        long noMeal = plan(DAY).getMemberId();
        long evening = plan(DAY).getMemberId();
        eat(evening, "18:00", 1600);

        batch.run();

        assertThat(goals.findByMemberIdAndGoalDate(noMeal, DAY)).isPresent();
        assertThat(goals.findByMemberIdAndGoalDate(evening, DAY)).isPresent();
        assertThat(recommended()).isEmpty();
    }

    /** 회원별 조회로 판정하는 {@code check}를 정답으로 삼아, 무작위 기록에서 두 판정이 같은지 본다. */
    @Test
    void 무작위_기록에서_회원별_판정과_같다() {
        Random random = new Random(20270102L);
        List<Long> expected = new ArrayList<>();
        int skipped = 0;
        for (int n = 0; n < 120; n++) {
            long member = member();
            for (int count = random.nextInt(4); count > 0; count--) {
                Meal meal =
                        eatAt(
                                member,
                                DAY.atStartOfDay().plusMinutes(random.nextInt(-120, 1_260)),
                                200 + random.nextInt(900));
                if (random.nextInt(4) == 0) delete(meal);
            }
            CoachingPlan plan = plans.findByMemberIdAndEndedOnIsNull(member).orElseThrow();
            if (batch.check(plan, DAY).isEmpty()) expected.add(member);
            else skipped++;
        }
        assertThat(expected).hasSizeGreaterThan(20);
        assertThat(skipped).isGreaterThan(20);

        batch.run();

        assertThat(recommended()).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void 만들_추천이_없으면_회원이_늘어도_쿼리_수가_같다() {
        addSkipped(1);
        long few = statementsOfRun();
        addSkipped(49);
        long many = statementsOfRun();

        assertThat(recommended()).hasSize(50);
        assertThat(many).isEqualTo(few);
    }

    @Test
    void 묶음_크기를_넘어도_모두_한_번씩_처리한다() {
        List<Long> members = goalMetMembers(LastMealBatch.CHUNK_SIZE + 1);

        batch.run();

        assertThat(recommended()).containsExactlyInAnyOrderElementsOf(members);
    }

    @Test
    void 한_묶음의_조회가_실패해도_다음_묶음은_처리하고_실패한_묶음은_다음_분에_처리한다() {
        List<Long> members = goalMetMembers(LastMealBatch.CHUNK_SIZE + 1);
        doThrow(new IllegalStateException("묶음 조회 실패"))
                .doCallRealMethod()
                .when(mealQueries)
                .dailyIntakes(anyCollection(), any());

        batch.run();
        assertThat(recommended()).containsExactly(members.getLast());

        batch.run();
        assertThat(recommended()).containsExactlyInAnyOrderElementsOf(members);
    }

    /** 식사 없음, 저녁 먹음, 상한 초과, 오늘 추천 있음을 하나씩 {@code sets}번 더한다. */
    private void addSkipped(int sets) {
        for (int n = 0; n < sets; n++) {
            member();
            eat(member(), "17:00", 1600);
            eat(member(), "08:00", 500);
            long done = member();
            eat(done, "08:00", 1600);
            recommend(done, DAY);
        }
    }

    private List<Long> goalMetMembers(int count) {
        return new TransactionTemplate(transactions)
                .execute(
                        status -> {
                            List<Long> members = new ArrayList<>();
                            for (int n = 0; n < count; n++) {
                                long member = member();
                                eat(member, "08:00", 1900);
                                members.add(member);
                            }
                            return members;
                        });
    }

    private long statementsOfRun() {
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean enabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            batch.run();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(enabled);
        }
    }

    private void recommend(long memberId, LocalDate date) {
        recommendations.save(
                LastMealRecommendation.goalMet(
                        memberId,
                        date,
                        new LastMealBasis(
                                BigDecimal.valueOf(TARGET),
                                ratio(),
                                1900,
                                BigDecimal.ONE,
                                BigDecimal.ONE,
                                BigDecimal.ONE)));
    }

    /** 오늘 추천이 있는 회원. */
    private List<Long> recommended() {
        return recommendations.findAll().stream()
                .filter(recommendation -> recommendation.getRecommendationDate().equals(DAY))
                .map(LastMealRecommendation::getMemberId)
                .toList();
    }

    /** 오늘 목표가 2,000kcal인 회원. */
    private long member() {
        CoachingPlan plan = plan(DAY.minusDays(3));
        goals.save(DailyGoal.of(plan, DAY, DAY));
        return plan.getMemberId();
    }

    private CoachingPlan plan(LocalDate startedOn) {
        return plans.save(
                CoachingPlan.weekly(
                        nextMember++,
                        new PlanInput(
                                Gender.MALE,
                                LocalDate.of(1995, 1, 1),
                                new BigDecimal("170"),
                                new BigDecimal("70"),
                                HealthGoal.MAINTAIN,
                                ActivityLevel.values()[0]),
                        BigDecimal.valueOf(TARGET),
                        ratio(),
                        null,
                        null,
                        startedOn));
    }

    private static MacroRatio ratio() {
        return new MacroRatio(new BigDecimal("40"), new BigDecimal("30"), new BigDecimal("30"));
    }

    private Meal eat(long memberId, String time, int kcal) {
        return eatAt(memberId, LocalDateTime.parse(DAY + "T" + time), kcal);
    }

    private Meal eatAt(long memberId, LocalDateTime eatenAt, int kcal) {
        var nutrition =
                new NutritionPer100g(
                        new BigDecimal("100"), BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE);
        return meals.save(
                Meal.record(
                        UUID.randomUUID().toString(),
                        memberId,
                        1,
                        eatenAt,
                        MealType.LUNCH,
                        List.of(MealItem.ofFood(1L, "음식", nutrition, new FoodAmount(kcal))),
                        eatenAt));
    }

    private void delete(Meal meal) {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status ->
                                meals.findOwnForUpdate(meal.getId(), meal.getMemberId())
                                        .orElseThrow()
                                        .delete(meal.getEatenAt()));
    }
}
