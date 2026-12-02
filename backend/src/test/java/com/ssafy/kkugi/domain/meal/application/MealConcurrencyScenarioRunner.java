package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.model.MealType;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 두 기기가 같은 식사를 고치거나 지우고, 잃어버린 응답을 같은 멱등 키로 다시 보내는 시나리오를 무작위로 돌린 뒤 불변조건을 확인한다. */
@Component
class MealConcurrencyScenarioRunner {

    static final long DEFAULT_SEED = 2026_11_24L;
    static final DateTimeFormatter LOG_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Seoul"));

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String[] NAMES = {"김밥", "라면", "만두", "쌀밥", "김치찌개"};
    private static final int CLEANUP_EVERY = 2_000;

    private final MealCommandService commandService;
    private final MealMutationService mutationService;
    private final MealIdempotencyService idempotencyService;
    private final JdbcTemplate jdbc;
    private final ReentrantLock cleanupLock = new ReentrantLock();

    MealConcurrencyScenarioRunner(
            MealCommandService commandService,
            MealMutationService mutationService,
            MealIdempotencyService idempotencyService,
            JdbcTemplate jdbc) {
        this.commandService = commandService;
        this.mutationService = mutationService;
        this.idempotencyService = idempotencyService;
        this.jdbc = jdbc;
    }

    /** 기본 검사(H2 하네스). 한 회원으로 순차 실행하고, 불변조건이 깨지면 바로 실패한다. */
    void run(long memberId, int scenarios) {
        for (int scenario = 0; scenario < scenarios; scenario++) {
            runOne(memberId, new Random(scenario), null);
        }
    }

    /**
     * 시나리오마다 다른 회원·식사로, 기기 두 대의 경합은 시나리오 안에서만 유지한 채 여러 일꾼이 동시에 돌린다. 불변조건 위반은 종류별로 세고 끝까지 돌린 뒤 보고한다.
     */
    RunReport runParallel(long baseMemberId, int scenarios, long seed, int workers, Path logFile) {
        int poolSize = Math.max(1, workers);
        Stats stats = new Stats();
        Instant started = Instant.now();
        prepareLog(logFile);
        log(
                logFile,
                "START scenarios=%d workers=%d seed=%d baseMemberId=%d time=%s Asia/Seoul"
                        .formatted(
                                scenarios,
                                poolSize,
                                seed,
                                baseMemberId,
                                LOG_TIME.format(ZonedDateTime.now(SEOUL))));
        cleanupLeftovers(baseMemberId, scenarios);
        ExecutorService pool = Executors.newFixedThreadPool(poolSize, workerFactory());
        try {
            for (int i = 0; i < scenarios; i++) {
                int scenario = i;
                pool.execute(
                        () -> {
                            try {
                                runOne(baseMemberId + scenario, new Random(seed + scenario), stats);
                            } catch (RuntimeException | Error e) {
                                stats.unexpected.incrementAndGet();
                                log(
                                        logFile,
                                        "ERROR scenario=%d memberId=%d %s: %s"
                                                .formatted(
                                                        scenario,
                                                        baseMemberId + scenario,
                                                        e.getClass().getSimpleName(),
                                                        e.getMessage()));
                            } finally {
                                long done = stats.completed.incrementAndGet();
                                if (done % CLEANUP_EVERY == 0 || done == scenarios) {
                                    try {
                                        cleanupAccumulated(baseMemberId, scenarios);
                                    } catch (RuntimeException e) {
                                        stats.unexpected.incrementAndGet();
                                        safeLog(
                                                logFile,
                                                "ERROR cleanup completed=%d %s: %s"
                                                        .formatted(
                                                                done,
                                                                e.getClass().getSimpleName(),
                                                                e.getMessage()));
                                    }
                                }
                                if (done % 1_000 == 0 || done == scenarios) {
                                    try {
                                        logProgress(
                                                logFile, stats, scenarios, started, seed, poolSize);
                                    } catch (RuntimeException ignored) {
                                        // 진행 줄 실패가 일꾼을 죽이면 안 된다.
                                    }
                                }
                            }
                        });
            }
        } finally {
            pool.shutdown();
            try {
                if (!pool.awaitTermination(2, TimeUnit.DAYS)) {
                    pool.shutdownNow();
                    throw new IllegalStateException("동시성 실행이 제한 시간 안에 끝나지 않았다");
                }
            } catch (InterruptedException e) {
                pool.shutdownNow();
                Thread.currentThread().interrupt();
                throw new IllegalStateException("동시성 실행이 중단되었다", e);
            }
        }
        cleanupAccumulated(baseMemberId, scenarios);
        Duration elapsed = Duration.between(started, Instant.now());
        RunReport report =
                new RunReport(
                        scenarios,
                        elapsed.toMillis(),
                        rate(stats.completed.get(), elapsed),
                        stats.silentOverwrite.get(),
                        stats.resurrection.get(),
                        stats.doubleCount.get(),
                        stats.unexpected.get(),
                        seed,
                        poolSize,
                        logFile);
        log(logFile, summaryLine(report));
        return report;
    }

    /** MySQL과 같은 머신에서 돌릴 때 OS·DB 몫을 남긴 일꾼 수. */
    static int defaultWorkers() {
        int cpus = Runtime.getRuntime().availableProcessors();
        return Math.max(4, Math.min(16, cpus <= 8 ? Math.max(4, cpus / 2) : cpus - 6));
    }

    private void runOne(long memberId, Random random, Stats stats) {
        String clientUuid = UUID.randomUUID().toString();
        OffsetDateTime eatenAt = todayNoon();
        long mealId =
                commandService
                        .save(
                                new MealSaveCommand(
                                        memberId,
                                        clientUuid,
                                        1,
                                        eatenAt,
                                        MealType.LUNCH,
                                        List.of(new MealItemCommand(null, null, "떡볶이"))))
                        .meal()
                        .id();
        try {
            Device[] devices = {new Device(), new Device()};
            State expected = read(mealId);
            int steps = 6 + random.nextInt(5);
            for (int step = 0; step < steps; step++) {
                Device device = devices[random.nextInt(devices.length)];
                int kind = random.nextInt(10);
                if (kind < 5) {
                    expected =
                            patch(
                                    memberId, mealId, eatenAt, device, expected, random, false,
                                    stats);
                } else if (kind < 8) {
                    expected = delete(memberId, mealId, device, expected, false, stats);
                } else {
                    expected = retry(memberId, mealId, eatenAt, device, expected, random, stats);
                }
                check(mealId, clientUuid, expected, stats);
            }
        } finally {
            jdbc.update("delete from meal_item where meal_id = ?", mealId);
            jdbc.update("delete from meal where id = ?", mealId);
            jdbc.update("delete from meal_idempotency_key where member_id = ?", memberId);
        }
    }

    private State patch(
            long memberId,
            long mealId,
            OffsetDateTime eatenAt,
            Device device,
            State expected,
            Random random,
            boolean retry,
            Stats stats) {
        String name = retry ? device.lastName : NAMES[random.nextInt(NAMES.length)];
        String key = retry ? device.lastKey : UUID.randomUUID().toString();
        long seen = retry ? device.lastExpected : expected.version;
        MealType type =
                retry ? device.lastType : (random.nextBoolean() ? MealType.SNACK : MealType.DINNER);
        MealChangeCommand command =
                new MealChangeCommand(
                        memberId,
                        mealId,
                        eatenAt,
                        type,
                        List.of(new MealItemCommand(null, null, name)),
                        seen);
        MealIdempotencyRequest idempotency =
                new MealIdempotencyRequest(
                        key,
                        MealIdempotencyService.fingerprint(
                                "PATCH", Long.toString(mealId), Long.toString(seen), name + type));
        device.lastKey = key;
        device.lastExpected = seen;
        device.lastType = type;
        device.lastName = name;
        device.lastWasDelete = false;
        MealIdempotencyBegin<ChangedMeal> begun =
                idempotencyService.beginChange(memberId, idempotency);
        if (begun.replayed()) {
            assertStateUnchanged(read(mealId), expected, stats);
            return expected;
        }
        idempotency = begun.lease();
        try {
            ChangedMeal changed = mutationService.change(command, idempotency);
            device.seenVersion = changed.version();
            return new State(changed.version(), false, changed.items().getFirst().getFoodName());
        } catch (MealVersionConflictException | MealException | MealIdempotencyException e) {
            idempotencyService.abort(memberId, idempotency);
            return expected;
        }
    }

    private State delete(
            long memberId, long mealId, Device device, State expected, boolean retry, Stats stats) {
        String key = retry ? device.lastKey : UUID.randomUUID().toString();
        long seen = retry ? device.lastExpected : expected.version;
        MealIdempotencyRequest idempotency =
                new MealIdempotencyRequest(
                        key,
                        MealIdempotencyService.fingerprint(
                                "DELETE", Long.toString(mealId), Long.toString(seen), ""));
        device.lastKey = key;
        device.lastExpected = seen;
        device.lastWasDelete = true;
        MealIdempotencyBegin<Boolean> begun = idempotencyService.beginDelete(memberId, idempotency);
        if (begun.replayed()) {
            State current = read(mealId);
            assertStateUnchanged(current, expected, stats);
            return expected;
        }
        idempotency = begun.lease();
        try {
            mutationService.delete(memberId, mealId, seen, idempotency);
            State current = read(mealId);
            if (stats == null) {
                assertThat(current.deleted).isTrue();
            }
            device.seenVersion = current.version;
            return new State(current.version, true, current.foodName);
        } catch (MealVersionConflictException | MealException | MealIdempotencyException e) {
            idempotencyService.abort(memberId, idempotency);
            return expected;
        }
    }

    private State retry(
            long memberId,
            long mealId,
            OffsetDateTime eatenAt,
            Device device,
            State expected,
            Random random,
            Stats stats) {
        if (device.lastKey == null) {
            return patch(memberId, mealId, eatenAt, device, expected, random, false, stats);
        }
        if (device.lastWasDelete) {
            return delete(memberId, mealId, device, expected, true, stats);
        }
        return patch(memberId, mealId, eatenAt, device, expected, random, true, stats);
    }

    private void check(long mealId, String clientUuid, State expected, Stats stats) {
        State current = read(mealId);
        Integer active =
                jdbc.queryForObject(
                        "select count(*) from meal where client_uuid = ? and deleted_at is null",
                        Integer.class,
                        clientUuid);
        int activeCount = active == null ? 0 : active;
        if (stats == null) {
            assertThat(current.deleted).isEqualTo(expected.deleted);
            assertThat(current.version).isEqualTo(expected.version);
            assertThat(current.foodName).isEqualTo(expected.foodName);
            assertThat(activeCount).isLessThanOrEqualTo(1);
            if (current.deleted) {
                assertThat(current.foodName).isNotNull();
            }
            return;
        }
        if (activeCount > 1) {
            stats.doubleCount.incrementAndGet();
        }
        if (expected.deleted && !current.deleted) {
            stats.resurrection.incrementAndGet();
        } else if (current.deleted != expected.deleted
                || current.version != expected.version
                || !java.util.Objects.equals(current.foodName, expected.foodName)) {
            stats.silentOverwrite.incrementAndGet();
        }
    }

    private void assertStateUnchanged(State current, State expected, Stats stats) {
        if (stats == null) {
            assertThat(current.version).isEqualTo(expected.version);
            assertThat(current.deleted).isEqualTo(expected.deleted);
            assertThat(current.foodName).isEqualTo(expected.foodName);
        }
    }

    private State read(long mealId) {
        return jdbc.queryForObject(
                "select version, deleted_at is not null, (select food_name from meal_item"
                        + " where meal_id = meal.id order by item_order limit 1) from meal where id = ?",
                (rs, rowNum) -> new State(rs.getLong(1), rs.getBoolean(2), rs.getString(3)),
                mealId);
    }

    private void cleanupLeftovers(long baseMemberId, int scenarios) {
        cleanupAccumulated(baseMemberId, scenarios);
        jdbc.update(
                "delete from meal_item where meal_id in (select id from meal"
                        + " where member_id >= ? and member_id < ?)",
                baseMemberId,
                baseMemberId + scenarios);
        jdbc.update(
                "delete from meal where member_id >= ? and member_id < ?",
                baseMemberId,
                baseMemberId + scenarios);
        jdbc.update(
                "delete from meal_idempotency_key where member_id >= ? and member_id < ?",
                baseMemberId,
                baseMemberId + scenarios);
    }

    private void cleanupAccumulated(long baseMemberId, int scenarios) {
        if (!cleanupLock.tryLock()) {
            return;
        }
        try {
            jdbc.execute("truncate table event_publication");
            jdbc.update(
                    "delete from member_badge where member_id >= ? and member_id < ?",
                    baseMemberId,
                    baseMemberId + scenarios);
        } finally {
            cleanupLock.unlock();
        }
    }

    private static ThreadFactory workerFactory() {
        AtomicInteger seq = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable);
            thread.setName("meal-concurrency-" + seq.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    private static void prepareLog(Path logFile) {
        try {
            if (logFile.getParent() != null) {
                Files.createDirectories(logFile.getParent());
            }
            Files.writeString(
                    logFile, "", StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("동시성 로그 파일을 만들지 못했다", e);
        }
    }

    private static void logProgress(
            Path logFile, Stats stats, int total, Instant started, long seed, int workers) {
        Duration elapsed = Duration.between(started, Instant.now());
        log(
                logFile,
                ("PROGRESS completed=%d/%d rate=%.1f/s elapsedMs=%d overwrite=%d resurrection=%d"
                                + " doubleCount=%d unexpected=%d seed=%d workers=%d time=%s Asia/Seoul")
                        .formatted(
                                stats.completed.get(),
                                total,
                                rate(stats.completed.get(), elapsed),
                                elapsed.toMillis(),
                                stats.silentOverwrite.get(),
                                stats.resurrection.get(),
                                stats.doubleCount.get(),
                                stats.unexpected.get(),
                                seed,
                                workers,
                                LOG_TIME.format(ZonedDateTime.now(SEOUL))));
    }

    static String summaryLine(RunReport report) {
        return "SUMMARY scenarios=%d durationMs=%d rate=%.1f/s overwrite=%d resurrection=%d"
                        .formatted(
                                report.scenarios(),
                                report.durationMs(),
                                report.scenariosPerSecond(),
                                report.silentOverwrite(),
                                report.resurrection())
                + " doubleCount=%d unexpected=%d seed=%d workers=%d time=%s Asia/Seoul"
                        .formatted(
                                report.doubleCount(),
                                report.unexpected(),
                                report.seed(),
                                report.workers(),
                                LOG_TIME.format(ZonedDateTime.now(SEOUL)));
    }

    private static final Object LOG_LOCK = new Object();

    private static void safeLog(Path logFile, String line) {
        try {
            log(logFile, line);
        } catch (RuntimeException ignored) {
            // 로그 실패는 시나리오 결과를 바꾸지 않는다.
        }
    }

    private static void log(Path logFile, String line) {
        // Gradle 테스트 작업자가 표준 출력을 읽지 않으면 flush가 막히므로 파일에만 쓴다.
        String entry = line + System.lineSeparator();
        synchronized (LOG_LOCK) {
            try {
                Files.writeString(
                        logFile, entry, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                throw new UncheckedIOException("동시성 로그를 쓰지 못했다", e);
            }
        }
    }

    private static double rate(long completed, Duration elapsed) {
        double seconds = Math.max(0.001, elapsed.toMillis() / 1000.0);
        return completed / seconds;
    }

    private static OffsetDateTime todayNoon() {
        return LocalDateTime.now(SEOUL)
                .toLocalDate()
                .atStartOfDay()
                .atOffset(ZoneOffset.ofHours(9));
    }

    private static final class Device {
        long seenVersion;
        String lastKey;
        long lastExpected;
        MealType lastType;
        String lastName;
        boolean lastWasDelete;
    }

    private record State(long version, boolean deleted, String foodName) {}

    private static final class Stats {
        final AtomicLong completed = new AtomicLong();
        final AtomicLong silentOverwrite = new AtomicLong();
        final AtomicLong resurrection = new AtomicLong();
        final AtomicLong doubleCount = new AtomicLong();
        final AtomicLong unexpected = new AtomicLong();
    }

    record RunReport(
            int scenarios,
            long durationMs,
            double scenariosPerSecond,
            long silentOverwrite,
            long resurrection,
            long doubleCount,
            long unexpected,
            long seed,
            int workers,
            Path logFile) {
        long violations() {
            return silentOverwrite + resurrection + doubleCount + unexpected;
        }
    }
}
