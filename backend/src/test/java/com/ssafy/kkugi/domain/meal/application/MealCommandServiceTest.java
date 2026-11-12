package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 플랜 S15P31E101-151 T19~T22. 저장을 실제 커밋·롤백으로 확인하므로 테스트 메서드를 트랜잭션으로 감싸지 않고 앞뒤로 Meal 테이블을 비운다. 동시 도착은
 * 두 스레드가 모두 UUID를 조회한 지점에서 멈췄다가 한쪽씩 커밋하게 해 재현한다(Growth의 {@code interleave}와 같은 방식). MySQL에서의 동작은
 * compose MySQL 대체 검증으로 본다.
 */
@SpringBootTest
class MealCommandServiceTest {

    private static final String UUID = "6f1c2d3e-4b5a-4c6d-8e7f-9a0b1c2d3e4f";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 13, 0);
    private static final NutritionPer100g RICE_PER_100G =
            new NutritionPer100g(
                    new BigDecimal("130"),
                    new BigDecimal("28.1"),
                    new BigDecimal("2.5"),
                    new BigDecimal("0.3"));

    @Autowired private MealCommandService service;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockitoSpyBean private MealRepository mealRepository;
    @MockitoSpyBean private FoodRepository foodRepository;
    @MockitoBean private MealClock mealClock;

    @BeforeEach
    @AfterEach
    void cleanMealTables() {
        jdbcTemplate.update("delete from meal_item");
        jdbcTemplate.update("delete from meal");
        jdbcTemplate.update("delete from food");
    }

    @BeforeEach
    void fixNow() {
        given(mealClock.now()).willReturn(NOW);
    }

    // T19
    @ParameterizedTest
    @CsvSource({"1, 2", "2, 1"})
    void 같은_UUID를_동시에_새로_만들면_높은_순번이_남는다(int firstRevision, int secondRevision) throws Exception {
        Map<Integer, MealSaveResult> results = new ConcurrentHashMap<>();

        interleave(
                () -> results.put(firstRevision, service.save(command(1L, firstRevision))),
                () -> results.put(secondRevision, service.save(command(1L, secondRevision))));

        assertThat(results.get(firstRevision).created()).isTrue();
        assertThat(results.get(secondRevision).created()).isFalse();
        assertThat(results.get(secondRevision).meal().clientRevision()).isEqualTo(2);
        assertOnlyMeal(1L, 2);
    }

    // T20
    @ParameterizedTest
    @CsvSource({"2, 3", "3, 2"})
    void 있는_식사를_동시에_고치면_높은_순번이_남는다(int firstRevision, int secondRevision) throws Exception {
        service.save(command(1L, 1));

        interleave(
                () -> service.save(command(1L, firstRevision)),
                () -> service.save(command(1L, secondRevision)));

        assertOnlyMeal(1L, 3);
    }

    // T21
    @Test
    void 다른_회원과_동시에_같은_UUID를_만들면_늦은_쪽은_409다() throws Exception {
        AtomicReference<Throwable> secondFailure = new AtomicReference<>();

        interleave(
                () -> service.save(command(2L, 1)),
                () -> {
                    try {
                        service.save(command(1L, 1));
                    } catch (RuntimeException e) {
                        secondFailure.set(e);
                    }
                });

        assertThat(secondFailure.get()).isExactlyInstanceOf(MealException.ClientUuidConflict.class);
        assertOnlyMeal(2L, 1);
    }

    // T22. 경합이 아닌 무결성 위반을 UUID 충돌로 바꾸거나 삼키지 않는다
    @Test
    void 중복이_아닌_무결성_위반은_그대로_올린다() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("다른 제약 위반");
        doThrow(violation).when(mealRepository).saveAndFlush(any(Meal.class));

        assertThatThrownBy(() -> service.save(command(1L, 1))).isSameAs(violation);

        verify(mealRepository, times(MealCommandService.MAX_ATTEMPTS))
                .saveAndFlush(any(Meal.class));
        assertThat(mealCount()).isZero();
    }

    // 플랜 S15P31E101-283 T14. 탈퇴로 회원 ID가 지워진 식사는 누구의 것도 아니므로, 같은 UUID의 저장은 NPE 없이 UUID 충돌이다
    @Test
    void 회원_ID가_없는_식사의_UUID로_저장하면_UUID_충돌이다() {
        service.save(command(1L, 1));
        jdbcTemplate.update("update meal set member_id = null where client_uuid = ?", UUID);

        assertThatThrownBy(() -> service.save(command(1L, 2)))
                .isExactlyInstanceOf(MealException.ClientUuidConflict.class);
        assertThatThrownBy(() -> service.save(command(2L, 1)))
                .isExactlyInstanceOf(MealException.ClientUuidConflict.class);

        Meal meal = mealRepository.findByClientUuid(UUID).orElseThrow();
        assertThat(meal.getMemberId()).isNull();
        assertThat(meal.getClientRevision()).isEqualTo(1);
        assertThat(mealCount()).isEqualTo(1);
    }

    // S15P31E101-179 C11
    @Test
    void 목록_음식은_음식_목록의_이름과_영양을_보관한다() {
        long rice = rice();

        MealSaveResult result =
                service.save(
                        command(
                                1L,
                                1,
                                List.of(
                                        new MealItemCommand(rice, 210, null),
                                        new MealItemCommand(null, null, "할머니 손만두"),
                                        new MealItemCommand(rice, 100, null))));

        List<MealItem> items = result.meal().items();
        assertThat(items).extracting(MealItem::getFoodId).containsExactly(rice, null, rice);
        assertThat(items).extracting(MealItem::getFoodName).containsExactly("쌀밥", "할머니 손만두", "쌀밥");
        assertThat(items.get(0).getNutritionPer100g()).isEqualTo(RICE_PER_100G);
        assertThat(items.get(0).nutrition().kcal()).isEqualByComparingTo("273");
        assertThat(items.get(2).nutrition().kcal()).isEqualByComparingTo("130");
        assertThat(result.meal().totalNutrition().kcal()).isEqualByComparingTo("403");
        verify(foodRepository).findUsableByIdIn(Set.of(rice), 1L);
    }

    // S15P31E101-179 C12. 151 T19의 엇갈린 커밋을 목록 음식으로 재현한다
    @ParameterizedTest
    @CsvSource({"1, 2", "2, 1"})
    void 목록_음식이_든_같은_UUID를_동시에_만들면_높은_순번이_남는다(int firstRevision, int secondRevision)
            throws Exception {
        long rice = rice();

        interleave(
                () -> service.save(riceCommand(firstRevision, rice)),
                () -> service.save(riceCommand(secondRevision, rice)));

        assertThat(mealCount()).isEqualTo(1);
        assertThat(mealRepository.findByClientUuid(UUID).orElseThrow().getClientRevision())
                .isEqualTo(2);
        Map<String, Object> item =
                jdbcTemplate.queryForMap("select food_id, food_name, grams from meal_item");
        assertThat(((Number) item.get("food_id")).longValue()).isEqualTo(rice);
        assertThat(item.get("food_name")).isEqualTo("쌀밥");
        assertThat(((Number) item.get("grams")).intValue()).isEqualTo(200);
    }

    // S15P31E101-179 C13
    @Test
    void 제공되지_않는_음식은_식사를_쓰지_않는다() {
        assertThatThrownBy(
                        () ->
                                service.save(
                                        command(
                                                1L,
                                                1,
                                                List.of(new MealItemCommand(999999L, 100, null)))))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);

        verify(mealRepository, never()).saveAndFlush(any(Meal.class));
        assertThat(mealCount()).isZero();
    }

    // T12 (S15P31E101-656)
    @Test
    void 자기_개인_음식으로_저장하면_영양이_합계에_들어간다() {
        long mandu = memberFood(1L);

        MealSaveResult result =
                service.save(command(1L, 1, List.of(new MealItemCommand(mandu, 200, null))));

        assertThat(result.meal().items()).extracting(MealItem::getFoodId).containsExactly(mandu);
        assertThat(result.meal().items().getFirst().getFoodName()).isEqualTo("할머니 손만두");
        assertThat(result.meal().totalNutrition().kcal()).isEqualByComparingTo("450");
    }

    // T13
    @Test
    void 다른_회원의_개인_음식으로는_저장하지_않는다() {
        long others = memberFood(2L);

        assertThatThrownBy(
                        () ->
                                service.save(
                                        command(
                                                1L,
                                                1,
                                                List.of(new MealItemCommand(others, 200, null)))))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
        assertThat(mealCount()).isZero();
    }

    // T15
    @Test
    void 개인_음식을_숨겨도_지난_식사의_이름과_영양은_그대로다() {
        long mandu = memberFood(1L);
        service.save(command(1L, 1, List.of(new MealItemCommand(mandu, 200, null))));

        Food food = foodRepository.findById(mandu).orElseThrow();
        food.hideBy(1L);
        foodRepository.save(food);

        Map<String, Object> item =
                jdbcTemplate.queryForMap(
                        "select food_id, food_name, kcal_per_100g, grams from meal_item");
        assertThat(((Number) item.get("food_id")).longValue()).isEqualTo(mandu);
        assertThat(item.get("food_name")).isEqualTo("할머니 손만두");
        assertThat((BigDecimal) item.get("kcal_per_100g")).isEqualByComparingTo("225");
        assertThat(((Number) item.get("grams")).intValue()).isEqualTo(200);
        assertThat(foodRepository.findById(mandu).orElseThrow().isActive()).isFalse();
    }

    private long memberFood(long owner) {
        return foodRepository
                .save(
                        Food.memberOwned(
                                owner,
                                java.util.UUID.randomUUID(),
                                "할머니 손만두",
                                200,
                                450,
                                null,
                                null,
                                null))
                .getId();
    }

    private long rice() {
        return foodRepository.save(new Food("TEST-RICE", "쌀밥", RICE_PER_100G, 210, true)).getId();
    }

    /** 순번 N은 쌀밥 N×100g을 12시 N분에 먹은 점심이다. */
    private static MealSaveCommand riceCommand(int revision, long rice) {
        return command(1L, revision, List.of(new MealItemCommand(rice, revision * 100, null)));
    }

    private static MealSaveCommand command(
            long memberId, int revision, List<MealItemCommand> items) {
        return new MealSaveCommand(
                memberId,
                UUID,
                revision,
                OffsetDateTime.of(2026, 10, 20, 12, revision, 0, 0, ZoneOffset.ofHours(9)),
                MealType.LUNCH,
                items);
    }

    /** 순번마다 내용이 다르다. 순번 N은 "음식N"을 12시 N분에 먹은 점심이다. */
    private static MealSaveCommand command(long memberId, int revision) {
        return command(
                memberId, revision, List.of(new MealItemCommand(null, null, "음식" + revision)));
    }

    private void assertOnlyMeal(long memberId, int revision) {
        assertThat(mealCount()).isEqualTo(1);
        Meal meal = mealRepository.findByClientUuid(UUID).orElseThrow();
        assertThat(meal.getMemberId()).isEqualTo(memberId);
        assertThat(meal.getClientRevision()).isEqualTo(revision);
        assertThat(meal.getEatenAt()).isEqualTo(LocalDateTime.of(2026, 10, 20, 12, revision));
        assertThat(
                        jdbcTemplate.queryForList(
                                "select food_name from meal_item order by item_order",
                                String.class))
                .containsExactly("음식" + revision);
    }

    private int mealCount() {
        return jdbcTemplate.queryForObject("select count(*) from meal", Integer.class);
    }

    /**
     * 두 저장이 모두 UUID 조회를 마친 지점에서 멈춘 뒤 {@code first}가 끝까지 커밋하고, 그다음 {@code second}가 이어서 진행한다. 각 스레드의
     * 첫 조회만 멈추므로 다시 쓰기는 그대로 지나간다.
     */
    private void interleave(Runnable first, Runnable second) throws Exception {
        CyclicBarrier bothRead = new CyclicBarrier(2);
        CountDownLatch firstDone = new CountDownLatch(1);
        Set<Thread> paused = ConcurrentHashMap.newKeySet();
        AtomicReference<Thread> secondThread = new AtomicReference<>();
        Answer<Object> pauseAfterRead =
                invocation -> {
                    Object result =
                            Mockito.mockingDetails(invocation.getMock())
                                    .getMockCreationSettings()
                                    .getDefaultAnswer()
                                    .answer(invocation);
                    Thread current = Thread.currentThread();
                    if (paused.add(current)) {
                        bothRead.await(10, TimeUnit.SECONDS);
                        if (current == secondThread.get()) {
                            firstDone.await(10, TimeUnit.SECONDS);
                        }
                    }
                    return result;
                };
        doAnswer(pauseAfterRead).when(mealRepository).findByClientUuid(anyString());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch secondKnown = new CountDownLatch(1);
            Future<?> b =
                    pool.submit(
                            () -> {
                                secondThread.set(Thread.currentThread());
                                secondKnown.countDown();
                                second.run();
                            });
            secondKnown.await(10, TimeUnit.SECONDS);
            Future<?> a =
                    pool.submit(
                            () -> {
                                try {
                                    first.run();
                                } finally {
                                    firstDone.countDown();
                                }
                            });
            a.get(30, TimeUnit.SECONDS);
            b.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            Mockito.reset(mealRepository);
        }
        assertThat(paused).as("두 저장이 모두 엇갈리는 지점을 지났다").hasSize(2);
    }
}
