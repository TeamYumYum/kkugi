package com.ssafy.kkugi.invariant;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import com.ssafy.kkugi.domain.coaching.application.CoachingWithdrawalCleanupScheduler;
import com.ssafy.kkugi.domain.coaching.application.DailyGoalJudgmentService;
import com.ssafy.kkugi.domain.coaching.application.PlanAdjustmentService;
import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentService;
import com.ssafy.kkugi.domain.growth.application.GrowthWithdrawalCleanupScheduler;
import com.ssafy.kkugi.domain.growth.application.RecordRewardReconciler;
import com.ssafy.kkugi.domain.meal.application.MealWithdrawalCleanupScheduler;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.payment.application.PaymentReconciliationService;
import com.ssafy.kkugi.domain.payment.application.PaymentRecoveryService;
import com.ssafy.kkugi.domain.workout.application.AiRoutinePassService;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobRunner;
import com.ssafy.kkugi.domain.workout.application.WorkoutWithdrawalCleanupScheduler;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimResult;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimedJob;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.event.EventPump;
import com.ssafy.kkugi.invariant.Interleaver.Op;
import com.ssafy.kkugi.invariant.Interleaver.Step;
import com.ssafy.kkugi.invariant.Interleaver.Trace;
import com.ssafy.kkugi.invariant.InvariantConfig.Clock2;
import com.ssafy.kkugi.invariant.InvariantConfig.Gateway;
import com.ssafy.kkugi.invariant.InvariantConfig.Recommender;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.function.BiFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 불변식 전수 검사의 공통 부분. 처음 상태를 한 번 만들어 두고, 순서마다 그 상태로 되돌린 뒤 두 작업을 정한 순서로 돌리고, 밀린 이벤트와 복구 작업까지 끝내고, 모든
 * 불변식을 확인한다.
 */
@Tag("invariant")
@SpringBootTest(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "kkugi.event.publication.dispatch-enabled=false",
            "logging.level.root=OFF",
            "spring.datasource.hikari.maximum-pool-size=12"
        })
@Import(InvariantConfig.class)
abstract class World {
    static final long A = 1L;
    static final long B = 2L;
    static final int BOUND = Integer.getInteger("invariant.bound", 2);
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int LIMIT = Integer.getInteger("invariant.limit", 1_000_000);

    static final MySQLContainer MYSQL =
            new MySQLContainer("mysql:8.4")
                    .withTmpFs(Map.of("/var/lib/mysql", "rw"))
                    .withUsername("root")
                    .withPassword("test")
                    .withCommand(
                            "--skip-log-bin",
                            "--innodb-flush-log-at-trx-commit=0",
                            "--innodb-lock-wait-timeout=3",
                            "--innodb-doublewrite=0",
                            "--max-connections=100");

    static {
        MYSQL.start();
    }

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", World::url);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    private static String url() {
        return MYSQL.getJdbcUrl()
                + "?allowMultiQueries=true&useSSL=false&allowPublicKeyRetrieval=true";
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired ApplicationContext context;
    @Autowired EventPump pump;
    @Autowired Clock2 clock;
    @Autowired Gateway gateway;
    @Autowired Recommender recommender;
    @Autowired MemberOnboardingService onboarding;
    @Autowired PaymentRecoveryService recovery;
    @Autowired PaymentReconciliationService reconciliation;
    @Autowired AiRoutineRecommendationJobLeaseRepository leases;
    @Autowired AiRoutineRecommendationJobRunner jobRunner;
    @Autowired AiRoutinePassService passes;
    @Autowired DailyGoalJudgmentService dailyJudgments;
    @Autowired WeeklyWorkoutJudgmentService weeklyJudgments;
    @Autowired RecordRewardReconciler rewards;
    @Autowired PlanAdjustmentService adjustments;
    @Autowired InvariantConfig.Notices invariantCounts;
    @Autowired WorkoutWithdrawalCleanupScheduler workoutCleanup;
    @Autowired MealWithdrawalCleanupScheduler mealCleanup;
    @Autowired CoachingWithdrawalCleanupScheduler coachingCleanup;
    @Autowired GrowthWithdrawalCleanupScheduler growthCleanup;

    /** 환불이 필요하다고 남긴 로그의 주문번호. 지금 코드가 환불 대상을 남기는 유일한 자리다. */
    private static final java.util.Set<String> REFUND_LOG =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static final AppenderBase<ILoggingEvent> REFUND_APPENDER =
            new AppenderBase<>() {
                @Override
                protected void append(ILoggingEvent event) {
                    if (event.getMessage().contains("환불이 필요하다")) {
                        REFUND_LOG.add(String.valueOf(event.getArgumentArray()[0]));
                    }
                }
            };

    /** 마이그레이션이 넣은 음식의 마지막 번호. 이보다 큰 음식은 시나리오가 만든 것이다. */
    private static long catalogFoods;

    private Connection watcher;
    private PreparedStatement waiting;
    private List<String> tables;
    private String restore;
    private Runnable restoreOutside = () -> {};

    /** 요청 하나, 배치 실행 하나, 이벤트 전달 하나. */
    record Action(String name, Callable<?> body) {}

    interface Body {
        void run() throws Exception;
    }

    static Action act(String name, Body body) {
        return new Action(
                name,
                () -> {
                    body.run();
                    return null;
                });
    }

    static LocalDate today() {
        return LocalDate.now(SEOUL);
    }

    static LocalDate monday() {
        return today().with(java.time.DayOfWeek.MONDAY);
    }

    @BeforeEach
    void prepareDatabase() throws SQLException {
        Logger recoveryLog = (Logger) LoggerFactory.getLogger(PaymentRecoveryService.class);
        recoveryLog.setLevel(Level.ERROR);
        recoveryLog.setAdditive(false);
        recoveryLog.detachAppender(REFUND_APPENDER);
        REFUND_APPENDER.start();
        recoveryLog.addAppender(REFUND_APPENDER);
        if (watcher == null) {
            watcher = DriverManager.getConnection(url(), "root", "test");
            waiting =
                    watcher.prepareStatement(
                            // 잠근 쪽이 같은 행을 고쳐 행이 옮겨지면 기다리는 잠금의 thread_id가 잠근 쪽으로 바뀐다. 그래서 자기가 만든 테이블
                            // 잠금으로 트랜잭션을 찾는다
                            "select 1 from performance_schema.threads t"
                                    + " join performance_schema.data_locks mine on mine.thread_id = t.thread_id"
                                    + " and mine.lock_type = 'TABLE'"
                                    + " join performance_schema.data_locks l"
                                    + " on l.engine_transaction_id = mine.engine_transaction_id"
                                    + " where t.processlist_id = ? and l.lock_status = 'WAITING' limit 1");
        }
        jdbc.execute(
                "create table if not exists inv_violation (rule_id varchar(10), detail varchar(100))");
        if (jdbc.queryForObject(
                        "select count(*) from information_schema.triggers where trigger_schema ="
                                + " database()",
                        Integer.class)
                == 0) {
            Rules.TRIGGERS.forEach(jdbc::execute);
        }
        tables =
                jdbc.queryForList(
                        "select table_name from information_schema.tables where table_schema ="
                                + " database() and table_type = 'BASE TABLE' and table_name not like"
                                + " 'snap\\_%' and table_name not in ('food', 'exercise', 'badge',"
                                + " 'flyway_schema_history', 'shedlock', 'food_catalog_guard')",
                        String.class);
        if (catalogFoods == 0) {
            catalogFoods = jdbc.queryForObject("select max(id) from food", Long.class);
        }
        Map<String, java.util.Set<String>> parents = new HashMap<>();
        jdbc.query(
                "select table_name, referenced_table_name from information_schema.key_column_usage where"
                        + " table_schema = database() and referenced_table_name is not null",
                row -> {
                    parents.computeIfAbsent(row.getString(1), t -> new java.util.HashSet<>())
                            .add(row.getString(2));
                });
        Interleaver.parents = parents;
        clear();
    }

    private void clear() {
        StringBuilder sql = new StringBuilder("set foreign_key_checks = 0;");
        tables.forEach(t -> sql.append("delete from ").append(t).append(';'));
        sql.append("delete from food where id > " + catalogFoods + ";set foreign_key_checks = 1");
        jdbc.execute(sql.toString());
        clock.reset();
        gateway.reset();
        recommender.down = false;
        restoreOutside = () -> {};
    }

    /** 지금 상태를 처음 상태로 삼는다. */
    private void snapshot() {
        StringBuilder sql = new StringBuilder("set foreign_key_checks = 0;");
        tables.forEach(t -> sql.append("delete from ").append(t).append(';'));
        sql.append("delete from food where id > " + catalogFoods + ";");
        List<String> all = new ArrayList<>(tables);
        all.add("food");
        for (String table : all) {
            String where = table.equals("food") ? " where id > " + catalogFoods : "";
            jdbc.execute("drop table if exists snap_" + table);
            if (jdbc.queryForObject("select count(*) from " + table + where, Integer.class) == 0) {
                continue;
            }
            String columns =
                    String.join(
                            ",",
                            jdbc.queryForList(
                                    "select concat('`', column_name, '`') from"
                                            + " information_schema.columns where table_schema = database()"
                                            + " and table_name = ? and generation_expression = '' order by"
                                            + " ordinal_position",
                                    String.class,
                                    table));
            jdbc.execute(
                    "create table snap_"
                            + table
                            + " as select "
                            + columns
                            + " from "
                            + table
                            + where);
            sql.append("insert into ")
                    .append(table)
                    .append(" (")
                    .append(columns)
                    .append(") select ")
                    .append(columns)
                    .append(" from snap_")
                    .append(table)
                    .append(';');
        }
        sql.append("set foreign_key_checks = 1");
        restore = sql.toString();
    }

    private static final long[] SPENT = new long[4];

    private static void spent(int part, long since) {
        SPENT[part] += System.nanoTime() - since;
    }

    private void restore() {
        REFUND_LOG.clear();
        invariantCounts.reset();
        long since = System.nanoTime();
        jdbc.execute(restore);
        spent(0, since);
        clock.reset();
        gateway.reset();
        recommender.down = false;
        restoreOutside.run();
    }

    /** 순서마다 DB 밖의 상태(결제사, 시계)를 이렇게 맞춘다. */
    void outside(Runnable setup) {
        restoreOutside = setup;
    }

    boolean waitsForLock(long connectionId) {
        try {
            waiting.setLong(1, connectionId);
            try (ResultSet row = waiting.executeQuery()) {
                return row.next();
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- 처음 상태를 만드는 재료 ----

    void member(long id) {
        jdbc.update("insert into member (id, status, role) values (?, 'ACTIVE', 'USER')", id);
        jdbc.update(
                "insert into social_account (member_id, provider, provider_user_id) values (?,"
                        + " 'KAKAO', ?)",
                id,
                "k" + id);
    }

    static ProfileCommand profile(String nickname, HealthGoal goal, String weight) {
        return new ProfileCommand(
                nickname,
                goal,
                Gender.FEMALE,
                LocalDate.of(1996, 3, 1),
                new BigDecimal("160"),
                new BigDecimal(weight),
                ActivityLevel.MODERATE);
    }

    /** 20일 전에 온보딩하고 계획과 성장 기록이 생긴 회원. 어제까지의 하루 목표는 판정이 끝났다. */
    void onboarded(long id) {
        member(id);
        onboarding.completeOnboarding(id, profile("회원" + id, HealthGoal.LOSE, "60"));
        drain();
        jdbc.update(
                "update member set onboarded_at = onboarded_at - interval 20 day where id = ?", id);
        jdbc.update(
                "update program set started_on = started_on - interval 20 day where member_id = ?",
                id);
        jdbc.update(
                "update growth_record set started_on = started_on - interval 20 day where member_id = ?",
                id);
        jdbc.update(
                "update weight_record set recorded_on = recorded_on - interval 20 day where member_id = ?",
                id);
        dailyJudgments.judgeUnjudgedDays();
        drain();
    }

    // ---- 이벤트 ----

    List<Long> pending() {
        return jdbc.queryForList(
                "select id from event_publication where processed_at is null and next_attempt_at is"
                        + " not null order by id",
                Long.class);
    }

    /** 밀린 이벤트를 두 번씩 전달한다. 전달이 이벤트를 또 내면 그것도 전달한다. */
    void drain() {
        for (int round = 0; round < 8; round++) {
            List<Long> ids = pending();
            if (ids.isEmpty()) {
                return;
            }
            onEventThread(() -> pump.deliver(ids, 2));
        }
    }

    /** 처음 상태에 밀려 있던 이벤트를 전달하는 작업. 처리 안 된 것을 한 바퀴 돈다. */
    Action deliver(String name, String handlerLike) {
        return act(
                name,
                () -> {
                    List<Long> ids =
                            jdbc.queryForList(
                                    "select id from event_publication where processed_at is null and"
                                            + " handler_id like ? order by id",
                                    Long.class,
                                    handlerLike);
                    pump.deliver(ids, 1);
                });
    }

    private static void onEventThread(Runnable work) {
        Throwable[] failure = new Throwable[1];
        Thread thread =
                new Thread(
                        () -> {
                            try {
                                work.run();
                            } catch (Throwable e) {
                                failure[0] = e;
                            }
                        },
                        "event-pump");
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        if (failure[0] != null) {
            throw new IllegalStateException(failure[0]);
        }
    }

    // ---- AI 워커 ----

    /** 임대가 바로 끝나는 워커 한 바퀴. 실행 중 임대를 잃는 가장 나쁜 경우를 만든다. */
    void work(Duration lease) {
        ClaimResult result =
                tx.execute(
                        status -> {
                            ClaimResult claimed = leases.claim(4, lease, LocalDateTime.now(SEOUL));
                            claimed.exhaustedIds().forEach(passes::restore);
                            return claimed;
                        });
        for (ClaimedJob job : result.claimed()) {
            jobRunner.run(job);
        }
    }

    // ---- 순서가 끝난 뒤 ----

    private boolean any(String sql) {
        return !jdbc.queryForList(sql + " limit 1").isEmpty();
    }

    /** 운영에서 저절로 도는 것을 끝까지 돌린다. */
    private void settleDown() {
        drain();
        if (any("select 1 from payment_order where status in ('CONFIRMING', 'UNKNOWN')")
                || !gateway.approved().isEmpty()) {
            for (Duration wait : List.of(Duration.ofMinutes(2), Duration.ofMinutes(40))) {
                clock.advance(wait);
                recovery.recoverDue();
            }
            LocalDateTime now = LocalDateTime.now(SEOUL);
            reconciliation.reconcile(now.minusDays(1), now.plusDays(1));
            drain();
        }
        for (int round = 0;
                round < 4
                        && any(
                                "select 1 from ai_routine_recommendation_job where status in"
                                        + " ('PENDING', 'RUNNING')");
                round++) {
            work(Duration.ofNanos(1_000));
        }
        if (any("select 1 from program where ended_on is null")) {
            dailyJudgments.judgeUnjudgedDays();
        }
        if (any("select 1 from weekly_workout_goal")) {
            weeklyJudgments.closeUnjudgedWeeks();
        }
        drain();
        if (any("select 1 from meal") || any("select 1 from workout_session")) {
            LocalDateTime now = LocalDateTime.now(SEOUL);
            rewards.reconcile(now.minusDays(2), now.plusDays(1));
            drain();
        }
        if (any("select 1 from member where status = 'DEACTIVATED'")) {
            workoutCleanup.daily();
            mealCleanup.daily();
            coachingCleanup.daily();
            growthCleanup.daily();
        }
    }

    /** B7. 탈퇴한 지 이틀이 지난 때로 옮기고 매일 정리를 돌린 뒤에도 남은 회원 행. */
    private List<String> leftovers() {
        List<String> broken = new ArrayList<>();
        List<Long> gone =
                jdbc.queryForList("select id from member where status = 'DEACTIVATED'", Long.class);
        if (gone.isEmpty()) {
            return broken;
        }
        jdbc.update(
                "update event_publication set processed_at = processed_at - interval 49 hour, created_at"
                        + " = created_at - interval 49 hour");
        jdbc.update("update meal_idempotency_key set expires_at = expires_at - interval 49 hour");
        pump.cleanUp();
        invoke("mealIdempotencyCleanup", "cleanUp");
        for (Long id : gone) {
            for (String table :
                    jdbc.queryForList(
                            "select table_name from information_schema.columns where table_schema ="
                                    + " database() and column_name = 'member_id' and table_name not like"
                                    + " 'snap\\_%' and table_name not in ('payment_order')",
                            String.class)) {
                Integer rows =
                        jdbc.queryForObject(
                                "select count(*) from " + table + " where member_id = ?",
                                Integer.class,
                                id);
                if (rows > 0) {
                    broken.add("B7 " + table);
                }
            }
            jdbc.queryForList(
                            "select distinct substring_index(event_type, '.', -1) from"
                                    + " event_publication where json_extract(payload, '$.memberId') = ?",
                            String.class,
                            id)
                    .forEach(type -> broken.add("B7e " + type));
        }
        return broken;
    }

    private void invoke(String bean, String method) {
        try {
            Object target = context.getBean(bean);
            var found = target.getClass().getDeclaredMethod(method);
            found.setAccessible(true);
            found.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- 돌리기 ----

    /** 작업들의 결과를 보고 더 확인할 것. 어긴 규칙을 돌려준다. */
    interface Extra extends BiFunction<List<Op>, List<String>, List<String>> {}

    /** 예외로 답하지만 4xx인 업무 거절이 있는 패키지. */
    private static final List<String> REFUSALS =
            List.of("com.ssafy.kkugi.domain.meal.application", "com.ssafy.kkugi.domain.meal.model");

    private static final Map<Class<?>, Map<String, Found>> FOUND_BY_CLASS = new HashMap<>();
    private static final Map<Class<?>, List<String>> SUMMARY_BY_CLASS = new HashMap<>();
    private final Map<String, Found> firsts =
            FOUND_BY_CLASS.computeIfAbsent(getClass(), c -> new TreeMap<>());
    private final List<String> summary =
            SUMMARY_BY_CLASS.computeIfAbsent(getClass(), c -> new ArrayList<>());

    private static final class Found {
        int count;
        List<String> sql;
        String detail;
    }

    /** 두 작업의 모든 순서와, 각 작업이 모든 지점에서 꺼지는 경우를 돌린다. */
    void explore(String name, Action first, Action second) {
        explore(name, first, second, (ops, sql) -> List.of());
    }

    void explore(String name, Action first, Action second, Extra extra) {
        drainOrKeep();
        snapshot();
        long start = System.nanoTime();
        int schedules = 0;
        int diverged = 0;
        int again = 0;
        int tries = 0;
        Map<String, Integer> errors = new TreeMap<>();
        Map<String, Integer> broken = new TreeMap<>();
        List<Step> next = List.of();
        Footprint one = new Footprint();
        Footprint two = new Footprint();
        int restarts = -1;
        while (next != null && schedules < LIMIT) {
            Op a = op("", first, -1);
            Op b = op("'", second, -1);
            if (reduce) {
                a.against(two);
                b.against(one);
            }
            Trace trace = runOnce(name, List.of(a, b), next, extra, broken, errors);
            if (reduce && (one.include(a.footprint) | two.include(b.footprint))) {
                // 새 테이블을 건드렸다. 앞에서 같다고 본 순서가 다를 수 있으므로 처음부터 다시 돌린다
                next = List.of();
                schedules = 0;
                tries = 0;
                restarts++;
                continue;
            }
            if (trace.diverged()) {
                // InnoDB가 이번에는 다른 곳에서 기다리게 해 정한 순서를 따라가지 못했다. 다시 돌려 그 순서를 채운다. 20번 더 해도 안 되면 지금의
                // 잠금이 허용하지 않는 순서로 보고 개수만 남긴다
                again++;
                if (tries++ < 20) {
                    continue;
                }
                diverged++;
            }
            tries = 0;
            schedules++;
            next = Interleaver.next(trace.steps());
        }
        boolean complete = next == null;
        int crashes = 0;
        for (List<Action> order : List.of(List.of(first, second), List.of(second, first))) {
            // 하나가 k번째 지점에서 꺼지고, 다시 시도하지 않거나, 다시 시도하거나, 다른 작업이 이어진다
            restore();
            Op whole = op("", order.get(0), -1);
            new Interleaver(this::waitsForLock, BOUND).run(List.of(whole), List.of());
            for (int k : crashPoints(whole.labels)) {
                List<Op> alone = List.of(op("", order.get(0), k));
                runOnce(name + " · 꺼짐", alone, List.of(), extra, broken, errors);
                crashes++;
                for (Action after : order) {
                    restore();
                    Op dead = op("", order.get(0), k);
                    Op retry = op("'", after, -1);
                    runAfterRestore(
                            name + " · 꺼진 뒤 " + after.name(),
                            List.of(List.of(dead), List.of(retry)),
                            List.of(),
                            extra,
                            broken,
                            errors);
                    crashes++;
                }
            }
        }
        String line =
                "%s | 순서 %d%s | 꺼짐 %d | 갈라짐 %d | %.1fs | 위반 %s | 오류 %s"
                        .formatted(
                                name,
                                schedules,
                                complete ? "" : "(중단)",
                                crashes,
                                diverged,
                                (System.nanoTime() - start) / 1e9,
                                broken,
                                errors);
        summary.add(line);
        restore();
        summary.add(
                "    다시 시작 "
                        + restarts
                        + " 순서 다시 맞춤 "
                        + again
                        + " 되돌리기 %.1f 실행 %.1f 마무리 %.1f 확인 %.1f"
                                .formatted(
                                        SPENT[0] / 1e9,
                                        SPENT[1] / 1e9,
                                        SPENT[2] / 1e9,
                                        SPENT[3] / 1e9));
        java.util.Arrays.fill(SPENT, 0);
        write();
        List<String> unexpected =
                broken.keySet().stream()
                        .filter(rule -> !KNOWN.contains(rule.split(" ")[0]))
                        .filter(rule -> !KNOWN.contains(rule + " @ " + name))
                        .toList();
        assertThat(unexpected).as("%s에서 깨진 규칙. 순서는 build/invariants에 있다", name).isEmpty();
    }

    /** 이미 찾아 둔 위반. 고치면 여기서 지운다. 목록에 없는 규칙이 깨지면 테스트가 실패한다. */
    private static final Set<String> KNOWN =
            Set.of("B7e", "P13", "C6-꺼짐", "C6-주간재조정이고침", "C6 @ 첫 계획 만들기 이벤트 × 프로필 수정");

    /** 결과가 같은 순서를 하나만 돌릴지. 결제 시계처럼 DB 밖의 상태를 함께 쓰는 시나리오는 끈다. */
    boolean reduce = true;

    /**
     * 서버가 꺼지면 DB는 끝나지 않은 트랜잭션을 되돌린다. 그래서 커밋, 외부 호출, 트랜잭션 밖의 쓰기가 없는 구간에서는 어디서 꺼져도 남는 상태가 같다. 구간마다 첫
     * 지점을 고른다.
     */
    private static List<Integer> crashPoints(List<String> labels) {
        List<Integer> points = new ArrayList<>();
        for (int k = 1; k < labels.size(); k++) {
            String before = labels.get(k - 1);
            boolean sql = before.matches("(?is)\\s*(select|insert|update|delete|with|set)\\b.*");
            if (!sql || before.endsWith(Interleaver.AUTO_COMMIT) || labels.get(k).equals("커밋 직후")) {
                points.add(k);
            }
        }
        return points;
    }

    /** 처음 상태에 이벤트를 일부러 남겨 둔 시나리오는 이 값을 켠다. */
    boolean keepPending;

    private void drainOrKeep() {
        if (!keepPending) {
            drain();
            jdbc.update("update event_publication set processed_at = processed_at");
        }
    }

    /** 두 번째 작업의 이름에는 작은따옴표를 붙여 같은 작업끼리 겹칠 때도 구분한다. */
    private static Op op(String mark, Action action, int crashAt) {
        return new Op(action.name() + mark, action.body(), crashAt);
    }

    private Trace runOnce(
            String name,
            List<Op> ops,
            List<Step> prefix,
            Extra extra,
            Map<String, Integer> broken,
            Map<String, Integer> errors) {
        restore();
        return runAfterRestore(name, List.of(ops), prefix, extra, broken, errors);
    }

    private Trace runAfterRestore(
            String name,
            List<List<Op>> phases,
            List<Step> prefix,
            Extra extra,
            Map<String, Integer> broken,
            Map<String, Integer> errors) {
        Trace trace = null;
        List<String> sql = new ArrayList<>();
        List<Op> ops = new ArrayList<>();
        List<String> rules = new ArrayList<>();
        for (List<Op> phase : phases) {
            long since = System.nanoTime();
            trace = new Interleaver(this::waitsForLock, BOUND).run(phase, prefix);
            spent(1, since);
            sql.addAll(trace.sql());
            ops.addAll(phase);
            if (trace.hung()) {
                rules.add("HANG");
            }
            rules.addAll(Rules.brokenAlways(jdbc));
        }
        for (Op op : ops) {
            if (op.error != null && !(op.error instanceof BusinessException) && !op.crashed()) {
                String type = op.error.getClass().getSimpleName();
                if (!REFUSALS.contains(op.error.getClass().getPackageName())) {
                    errors.merge(type, 1, Integer::sum);
                    Found entry =
                            firsts.computeIfAbsent("오류 " + type + " @ " + name, k -> new Found());
                    if (entry.count++ == 0) {
                        entry.sql = sql;
                        entry.detail = String.valueOf(op.error.getMessage());
                    }
                }
            }
        }
        invariantCounts
                .sent()
                .forEach(
                        (key, count) -> {
                            if (count > 1) {
                                rules.add(key + " 알림 " + count + "번");
                            }
                        });
        rules.addAll(extra.apply(ops, sql));
        long settling = System.nanoTime();
        settleDown();
        spent(2, settling);
        long checking = System.nanoTime();
        List<String> refunds =
                jdbc.queryForList(
                        "select o.order_no from payment_order o join member m on m.id = o.member_id where"
                                + " o.status = 'PAID' and m.status = 'DEACTIVATED' and not exists (select 1"
                                + " from payment_ledger_entry l where l.payment_order_id = o.id and"
                                + " l.created_at < m.deactivated_at)",
                        String.class);
        rules.addAll(Rules.brokenSettled(jdbc, gateway));
        rules.addAll(leftovers());
        refunds.stream()
                .filter(no -> !REFUND_LOG.contains(no))
                .forEach(no -> rules.add("P13 " + no));
        if (name.contains(" · 꺼")) {
            // 서버가 꺼져서 깨진 것과 두 요청이 겹쳐서 깨진 것을 나눈다
            rules.replaceAll(rule -> rule.startsWith("C6 ") ? "C6-꺼짐" + rule.substring(2) : rule);
        }
        if (rules.stream().anyMatch(rule -> rule.startsWith("C6"))) {
            // 문서가 정한 회복 경로다. 다음 주간 재조정이 고치는지 본다
            jdbc.queryForList("select id from member where status = 'ACTIVE'", Long.class)
                    .forEach(adjustments::adjustWeekly);
            rules.add(
                    Rules.brokenSettled(jdbc, gateway).stream().anyMatch(r -> r.startsWith("C6"))
                            ? "C6-주간재조정뒤에도남음"
                            : "C6-주간재조정이고침");
        }
        spent(3, checking);
        rules.stream()
                .collect(
                        LinkedHashMap<String, String>::new,
                        (m, r) -> m.putIfAbsent(ruleOf(r), r),
                        Map::putAll)
                .forEach(
                        (rule, detail) -> {
                            broken.merge(rule, 1, Integer::sum);
                            Found entry =
                                    firsts.computeIfAbsent(rule + " @ " + name, key -> new Found());
                            if (entry.count++ == 0) {
                                entry.sql = sql;
                                entry.detail = detail;
                            }
                        });
        return trace;
    }

    private static String ruleOf(String text) {
        return text.startsWith("B7") ? text : text.split(" ")[0];
    }

    private void write() {
        StringBuilder text = new StringBuilder();
        summary.forEach(line -> text.append(line).append('\n'));
        text.append("\n==== 위반마다 처음 나온 순서\n");
        firsts.forEach(
                (key, found) -> {
                    text.append("\n## ")
                            .append(key)
                            .append(" (")
                            .append(found.count)
                            .append("번)\n");
                    text.append(found.detail).append('\n');
                    found.sql.forEach(
                            line ->
                                    text.append("  ")
                                            .append(line, 0, Math.min(line.length(), 200))
                                            .append('\n'));
                });
        try {
            Path directory = Path.of("build/invariants");
            Files.createDirectories(directory);
            Files.writeString(directory.resolve(getClass().getSimpleName() + ".txt"), text);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
