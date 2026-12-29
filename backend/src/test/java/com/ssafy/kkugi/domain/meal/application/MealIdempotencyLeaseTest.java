package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealIdempotencyKey;
import com.ssafy.kkugi.domain.meal.model.MealIdempotencyKeyRepository;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 서버가 쓰기 도중에 죽어 남은 시작 줄(STARTED)을 같은 키의 재시도가 넘겨받는지 본다. 넘겨받기는 하나만 성공해야 하고, 넘겨받힌 앞 요청이 늦게 끝나도 식사가 두 번
 * 바뀌지 않아야 한다. 쓰기 트랜잭션이 커밋되어야 하므로 테스트 메서드를 트랜잭션으로 감싸지 않는다.
 */
@SpringBootTest
class MealIdempotencyLeaseTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final long MEMBER = 979_308L;

    @Autowired private MealIdempotencyService idempotency;
    @Autowired private MealMutationService mutations;
    @Autowired private MealRepository mealRepository;
    @Autowired private MealIdempotencyKeyRepository keyRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.update(
                "delete from meal_item where meal_id in (select id from meal where member_id = ?)",
                MEMBER);
        jdbc.update("delete from meal where member_id = ?", MEMBER);
        jdbc.update("delete from meal_idempotency_key where member_id = ?", MEMBER);
    }

    @Test
    void 시작한_지_오래된_줄은_재시도가_넘겨받아_한_번만_적용한다() {
        long mealId = saveToday("떡볶이");
        String key = "crashed-" + UUID.randomUUID();
        MealIdempotencyRequest request = request(mealId, key, "김밥");
        LocalDateTime crashedAt = insertStarted(key, request.fingerprint(), 10);

        MealIdempotencyBegin<ChangedMeal> begun = idempotency.beginChange(MEMBER, request);

        assertThat(begun.replayed()).isFalse();
        assertThat(begun.lease().leaseStartedAt()).isAfter(crashedAt);
        assertThat(startedAt(key)).isEqualTo(begun.lease().leaseStartedAt());
        ChangedMeal changed = mutations.change(command(mealId, "김밥", 0L), begun.lease());
        assertThat(changed.version()).isEqualTo(1L);
        assertThat(status(key)).isEqualTo("SUCCEEDED");

        MealIdempotencyBegin<ChangedMeal> again = idempotency.beginChange(MEMBER, request);
        assertThat(again.replayed()).isTrue();
        assertThat(again.replay().version()).isEqualTo(1L);
        assertThat(version(mealId)).isEqualTo(1L);
        assertThat(foodNames(mealId)).containsExactly("김밥");
    }

    @Test
    void 만료를_확인한_뒤_다른_요청이_넘겨받은_줄은_지우지_않는다() {
        String key = "expired-" + UUID.randomUUID();
        LocalDateTime startedAt = insertStarted(key, "0".repeat(64), 0);
        long id = keyRepository.findByMemberIdAndIdempotencyKey(MEMBER, key).orElseThrow().getId();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        LocalDateTime expiresAt = startedAt.plus(MealIdempotencyKey.TTL);

        int beforeExpiry =
                transaction.execute(
                        tx -> keyRepository.deleteExpired(id, expiresAt.minusSeconds(1)));
        assertThat(beforeExpiry).isZero();
        assertThat(status(key)).isEqualTo("STARTED");

        int afterExpiry =
                transaction.execute(
                        tx -> keyRepository.deleteExpired(id, expiresAt.plusSeconds(1)));
        assertThat(afterExpiry).isEqualTo(1);
    }

    @Test
    void 아직_처리_중인_줄은_넘겨받지_않는다() {
        long mealId = saveToday("떡볶이");
        String key = "running-" + UUID.randomUUID();
        MealIdempotencyRequest request = request(mealId, key, "김밥");
        LocalDateTime runningSince = insertStarted(key, request.fingerprint(), 0);

        assertThatThrownBy(() -> idempotency.beginChange(MEMBER, request))
                .isInstanceOf(MealIdempotencyException.InProgress.class);

        assertThat(startedAt(key)).isEqualTo(runningSince);
        assertThat(status(key)).isEqualTo("STARTED");
        assertThat(version(mealId)).isZero();
    }

    @Test
    void 오래된_줄이라도_다른_본문이면_넘겨받지_않는다() {
        long mealId = saveToday("떡볶이");
        String key = "crashed-other-" + UUID.randomUUID();
        LocalDateTime crashedAt = insertStarted(key, request(mealId, key, "라면").fingerprint(), 10);

        assertThatThrownBy(() -> idempotency.beginChange(MEMBER, request(mealId, key, "김밥")))
                .isInstanceOf(MealIdempotencyException.KeyReused.class);

        assertThat(startedAt(key)).isEqualTo(crashedAt);
    }

    @Test
    void 넘겨받힌_앞_요청은_늦게_끝나도_식사를_바꾸지_못하고_새_요청의_줄을_지우지_않는다() {
        long mealId = saveToday("떡볶이");
        String key = "slow-" + UUID.randomUUID();
        MealIdempotencyRequest request = request(mealId, key, "김밥");
        LocalDateTime slowStartedAt = insertStarted(key, request.fingerprint(), 10);
        // 넘겨받기 기준보다 오래 걸린 앞 요청이 아직 살아 있다
        MealIdempotencyRequest slow = request.withLease(slowStartedAt);

        MealIdempotencyBegin<ChangedMeal> taker = idempotency.beginChange(MEMBER, request);
        assertThat(taker.replayed()).isFalse();

        assertThatThrownBy(() -> mutations.change(command(mealId, "김밥", 0L), slow))
                .isInstanceOf(MealIdempotencyException.InProgress.class);
        assertThat(version(mealId)).isZero();
        assertThat(foodNames(mealId)).containsExactly("떡볶이");

        idempotency.abort(MEMBER, slow);
        assertThat(status(key)).isEqualTo("STARTED");
        assertThat(startedAt(key)).isEqualTo(taker.lease().leaseStartedAt());

        ChangedMeal changed = mutations.change(command(mealId, "김밥", 0L), taker.lease());
        assertThat(changed.version()).isEqualTo(1L);
        assertThat(status(key)).isEqualTo("SUCCEEDED");
        assertThat(foodNames(mealId)).containsExactly("김밥");
    }

    @Test
    void 넘겨받힌_앞_삭제는_식사를_지우지_못한다() {
        long mealId = saveToday("떡볶이");
        String key = "slow-delete-" + UUID.randomUUID();
        MealIdempotencyRequest request =
                new MealIdempotencyRequest(
                        key,
                        MealIdempotencyService.fingerprint(
                                "DELETE", Long.toString(mealId), "0", ""));
        LocalDateTime slowStartedAt = insertStarted(key, request.fingerprint(), 10);

        MealIdempotencyBegin<Boolean> taker = idempotency.beginDelete(MEMBER, request);
        assertThat(taker.replayed()).isFalse();

        assertThatThrownBy(
                        () ->
                                mutations.delete(
                                        MEMBER, mealId, 0L, request.withLease(slowStartedAt)))
                .isInstanceOf(MealIdempotencyException.InProgress.class);
        assertThat(isDeleted(mealId)).isFalse();

        mutations.delete(MEMBER, mealId, 0L, taker.lease());
        assertThat(isDeleted(mealId)).isTrue();
        assertThat(idempotency.beginDelete(MEMBER, request).replayed()).isTrue();
    }

    @Test
    void 같은_시작_줄을_읽은_두_요청이_넘겨받으면_하나만_바꾼다() {
        long mealId = saveToday("떡볶이");
        String key = "cas-" + UUID.randomUUID();
        LocalDateTime crashedAt = insertStarted(key, request(mealId, key, "김밥").fingerprint(), 10);
        long id =
                jdbc.queryForObject(
                        "select id from meal_idempotency_key where member_id = ? and"
                                + " idempotency_key = ?",
                        Long.class,
                        MEMBER,
                        key);
        LocalDateTime first = LocalDateTime.now(SEOUL).truncatedTo(ChronoUnit.MICROS);
        LocalDateTime second = first.plusNanos(1_000);
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);

        // 둘 다 crashedAt을 읽은 뒤 넘겨받으려 한다. 먼저 바꾼 쪽만 1이다
        Integer firstTaken =
                transactions.execute(
                        tx ->
                                keyRepository.takeOver(
                                        id,
                                        MealIdempotencyKey.Status.STARTED,
                                        crashedAt,
                                        first,
                                        first.plusHours(24)));
        Integer secondTaken =
                transactions.execute(
                        tx ->
                                keyRepository.takeOver(
                                        id,
                                        MealIdempotencyKey.Status.STARTED,
                                        crashedAt,
                                        second,
                                        second.plusHours(24)));

        assertThat(firstTaken).isEqualTo(1);
        assertThat(secondTaken).isZero();
        assertThat(startedAt(key)).isEqualTo(first);
    }

    @Test
    void 동시에_넘겨받으려_하면_하나만_넘겨받고_식사는_한_번만_바뀐다() throws Exception {
        int rounds = 30;
        int racers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(racers);
        try {
            for (int round = 0; round < rounds; round++) {
                long mealId = saveToday("떡볶이");
                String key = "race-" + round + "-" + UUID.randomUUID();
                MealIdempotencyRequest request = request(mealId, key, "김밥");
                insertStarted(key, request.fingerprint(), 10);
                CountDownLatch ready = new CountDownLatch(racers);
                CountDownLatch go = new CountDownLatch(1);
                List<Future<String>> results = new ArrayList<>();
                for (int i = 0; i < racers; i++) {
                    results.add(
                            pool.submit(
                                    () -> {
                                        ready.countDown();
                                        go.await();
                                        return race(mealId, request);
                                    }));
                }
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
                go.countDown();
                List<String> outcomes = new ArrayList<>();
                for (Future<String> result : results) {
                    outcomes.add(result.get(30, TimeUnit.SECONDS));
                }

                assertThat(outcomes)
                        .as("round %d: %s", round, outcomes)
                        .containsOnlyOnce("APPLIED");
                // 넘겨받지 못한 쪽은 처리 중(409)이거나, 넘겨받은 쪽이 끝난 뒤에 와서 처음 응답을 다시 받는다
                assertThat(outcomes)
                        .allMatch(
                                o ->
                                        o.equals("APPLIED")
                                                || o.equals("IN_PROGRESS")
                                                || o.equals("REPLAYED"));
                assertThat(version(mealId)).isEqualTo(1L);
                assertThat(status(key)).isEqualTo("SUCCEEDED");
                assertThat(idempotency.beginChange(MEMBER, request).replay().version())
                        .isEqualTo(1L);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private String race(long mealId, MealIdempotencyRequest request) {
        MealIdempotencyBegin<ChangedMeal> begun;
        try {
            begun = idempotency.beginChange(MEMBER, request);
        } catch (MealIdempotencyException.InProgress e) {
            return "IN_PROGRESS";
        }
        if (begun.replayed()) {
            return "REPLAYED";
        }
        try {
            mutations.change(command(mealId, "김밥", 0L), begun.lease());
            return "APPLIED";
        } catch (RuntimeException e) {
            idempotency.abort(MEMBER, begun.lease());
            return "FAILED " + e;
        }
    }

    private MealIdempotencyRequest request(long mealId, String key, String foodName) {
        return new MealIdempotencyRequest(
                key,
                MealIdempotencyService.fingerprint(
                        "PATCH", Long.toString(mealId), "0", foodName + MealType.SNACK));
    }

    private MealChangeCommand command(long mealId, String foodName, long expectedVersion) {
        return new MealChangeCommand(
                MEMBER,
                mealId,
                LocalDateTime.now(SEOUL)
                        .toLocalDate()
                        .atStartOfDay()
                        .atZone(SEOUL)
                        .toOffsetDateTime(),
                MealType.SNACK,
                List.of(new MealItemCommand(null, null, foodName)),
                expectedVersion);
    }

    /** 서버가 쓰기 도중에 죽은 것처럼, 몇 분 전에 시작해 끝나지 않은 줄을 남긴다. */
    private LocalDateTime insertStarted(String key, String fingerprint, int minutesAgo) {
        LocalDateTime startedAt =
                LocalDateTime.now(SEOUL).minusMinutes(minutesAgo).truncatedTo(ChronoUnit.MICROS);
        jdbc.update(
                "insert into meal_idempotency_key"
                        + " (member_id, idempotency_key, request_fingerprint, status, created_at,"
                        + " expires_at, updated_at) values (?, ?, ?, 'STARTED', ?, ?, ?)",
                MEMBER,
                key,
                fingerprint,
                startedAt,
                startedAt.plusHours(24),
                startedAt);
        return startedAt;
    }

    private long saveToday(String foodName) {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        return mealRepository
                .save(
                        Meal.record(
                                UUID.randomUUID().toString(),
                                MEMBER,
                                1,
                                now.toLocalDate().atStartOfDay(),
                                MealType.LUNCH,
                                List.of(MealItem.unlisted(foodName)),
                                now))
                .getId();
    }

    private LocalDateTime startedAt(String key) {
        return jdbc.queryForObject(
                "select created_at from meal_idempotency_key where member_id = ? and"
                        + " idempotency_key = ?",
                LocalDateTime.class,
                MEMBER,
                key);
    }

    private String status(String key) {
        return jdbc.queryForObject(
                "select status from meal_idempotency_key where member_id = ? and"
                        + " idempotency_key = ?",
                String.class,
                MEMBER,
                key);
    }

    private long version(long mealId) {
        return jdbc.queryForObject("select version from meal where id = ?", Long.class, mealId);
    }

    private boolean isDeleted(long mealId) {
        return jdbc.queryForObject(
                        "select count(*) from meal where id = ? and deleted_at is not null",
                        Integer.class,
                        mealId)
                == 1;
    }

    private List<String> foodNames(long mealId) {
        return jdbc.queryForList(
                "select food_name from meal_item where meal_id = ? order by item_order",
                String.class,
                mealId);
    }
}
