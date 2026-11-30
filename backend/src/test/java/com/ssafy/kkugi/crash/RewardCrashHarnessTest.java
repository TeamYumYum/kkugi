package com.ssafy.kkugi.crash;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.crash.RewardLedger.Ack;
import com.ssafy.kkugi.crash.RewardLedger.Report;
import com.ssafy.kkugi.domain.growth.application.RecordRewardReconciler;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * S15P31E101-804: 식사 저장 직후, 메시지 발행 직후, 보상 반영 직후에 서버 프로세스를 정해진 횟수만큼 강제 종료한 뒤, 성공 응답을 받은 식사를 원본부터 보상
 * 내역까지 대조한다.
 *
 * <p>서버는 이 JVM이 아니라 따로 띄운 자식 JVM({@link RewardCrashChild})이다. 이 테스트는 HTTP로 식사를 저장하고, 자식이 {@link
 * CrashPoint}에서 멈췄다고 알리면 {@link Process#destroyForcibly()}로 죽인다. 여러 자식이 같은 MySQL을 함께 쓰므로 blue/green
 * 배포처럼 서버 여러 대가 겹쳐 도는 상황도 함께 본다. 강제 종료를 모두 채우면 죽이지 않는 서버를 하나 띄워 발행 기록 릴레이가 밀린 줄을 모두 처리할 때까지 기다린 뒤
 * 대조한다.
 *
 * <p>Docker MySQL 8.4가 필요하다. 기본 빌드와 {@code mysqlTest}에서 빼고 {@code ./gradlew rewardCrashTest}로 돌린다.
 * 매번 새 데이터베이스({@code kkugi_ch06_<시각>})를 만들어 Flyway로 스키마를 만든다.
 */
@Tag("rewardCrash")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class RewardCrashHarnessTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(SEOUL);
    private static final DateTimeFormatter LOG_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(SEOUL);
    private static final CrashPoint[] POINTS = {
        CrashPoint.AFTER_MEAL_COMMIT, CrashPoint.AFTER_PUBLISH, CrashPoint.AFTER_REWARD
    };
    private static final Pattern MEAL_ID =
            Pattern.compile("\"data\"\\s*:\\s*\\{\\s*\"id\"\\s*:\\s*(\\d+)");
    private static final long FIRST_MEMBER = 6_000_000L;

    static final String HOST = System.getProperty("kkugi.reward.crash.db.host", "127.0.0.1");
    static final String PORT = System.getProperty("kkugi.reward.crash.db.port", "13307");
    static final String USER = System.getProperty("kkugi.reward.crash.db.user", "root");
    static final String PASSWORD =
            System.getenv().getOrDefault("KKUGI_REWARD_CRASH_DB_PASSWORD", "");
    static final String DATABASE =
            System.getProperty(
                    "kkugi.reward.crash.db.name", "kkugi_ch06_" + STAMP.format(Instant.now()));

    private final int crashes = Integer.getInteger("kkugi.reward.crash.crashes", 30);
    private final int lanes = Integer.getInteger("kkugi.reward.crash.lanes", 4);
    private final int clients = Integer.getInteger("kkugi.reward.crash.clients", 6);
    private final long seed = Long.getLong("kkugi.reward.crash.seed", 2026_11_25L);
    private final Path reportDir =
            Path.of(System.getProperty("kkugi.reward.crash.reports", "build/reports/reward-crash"));

    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService jwt;
    @Autowired RecordRewardReconciler reconciler;
    @Autowired ThreadPoolTaskExecutor eventExecutor;

    private final AtomicLong nextMember = new AtomicLong(FIRST_MEMBER);
    private final ConcurrentLinkedQueue<Ack> acks = new ConcurrentLinkedQueue<>();
    private final AtomicLongArray crashesByPoint = new AtomicLongArray(POINTS.length);
    private final AtomicInteger plannedRuns = new AtomicInteger();
    private final AtomicInteger doneCrashes = new AtomicInteger();
    private final AtomicLong noCrashRuns = new AtomicLong();
    private final AtomicLong requests = new AtomicLong();
    private final AtomicLong failedRequests = new AtomicLong();
    private final AtomicLong bootMillis = new AtomicLong();
    private final AtomicLong boots = new AtomicLong();
    private long chickenId;
    private PrintWriter log;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws SQLException {
        String admin = "jdbc:mysql://%s:%s/?serverTimezone=Asia/Seoul".formatted(HOST, PORT);
        try (Connection connection = DriverManager.getConnection(admin, USER, PASSWORD);
                Statement statement = connection.createStatement()) {
            statement.execute(
                    "create database if not exists " + DATABASE + " character set utf8mb4");
        }
        registry.add("spring.datasource.url", RewardCrashHarnessTest::jdbcUrl);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
    }

    static String jdbcUrl() {
        return "jdbc:mysql://%s:%s/%s?serverTimezone=Asia/Seoul&characterEncoding=UTF-8"
                .formatted(HOST, PORT, DATABASE);
    }

    @Test
    void 강제_종료를_반복해도_성공한_식사의_보상은_빠지지도_두_번_주지도_않는다() throws Exception {
        Files.createDirectories(reportDir);
        log =
                new PrintWriter(
                        Files.newBufferedWriter(
                                reportDir.resolve("reward-crash.log"),
                                StandardCharsets.UTF_8,
                                StandardOpenOption.CREATE,
                                StandardOpenOption.TRUNCATE_EXISTING),
                        true);
        Instant started = Instant.now();
        log(
                "START crashes=%d lanes=%d clients=%d seed=%d database=%s"
                        .formatted(crashes, lanes, clients, seed, DATABASE));
        chickenId = seedChicken();

        ExecutorService lanePool = Executors.newFixedThreadPool(lanes);
        List<CompletableFuture<Void>> running = new ArrayList<>();
        for (int lane = 0; lane < lanes; lane++) {
            int laneNo = lane;
            running.add(CompletableFuture.runAsync(() -> runLane(laneNo), lanePool));
        }
        CompletableFuture.allOf(running.toArray(CompletableFuture[]::new)).join();
        lanePool.shutdown();
        Duration crashPhase = Duration.between(started, Instant.now());
        log(
                "CRASH-PHASE-DONE crashes=%d byPoint=%s noCrashRuns=%d acked=%d requests=%d failed=%d avgBootMs=%d elapsedMs=%d"
                        .formatted(
                                doneCrashes.get(),
                                byPoint(),
                                noCrashRuns.get(),
                                acks.size(),
                                requests.get(),
                                failedRequests.get(),
                                boots.get() == 0 ? 0 : bootMillis.get() / boots.get(),
                                crashPhase.toMillis()));

        Duration recovery = recover();
        Report afterRecovery = RewardLedger.reconcile(jdbc, acks, FIRST_MEMBER, nextMember.get());
        log(afterRecovery.line("after-recovery"));
        Report finalReport = afterRecoveryHook(afterRecovery);

        Duration total = Duration.between(started, Instant.now());
        double mealsPerSecond = acks.size() / Math.max(1.0, crashPhase.toMillis() / 1000.0);
        log(
                ("SUMMARY crashes=%d byPoint=%s ackedMeals=%d missingProcessing=%d duplicateGrants=%d"
                                + " unexpectedGrants=%d duplicateNotifications=%d recoveryMs=%d totalMs=%d"
                                + " ackedMealsPerSec=%.1f hoursFor10M=%.1f database=%s")
                        .formatted(
                                doneCrashes.get(),
                                byPoint(),
                                finalReport.ackedMeals(),
                                finalReport.missingProcessing(),
                                finalReport.duplicateGrants(),
                                finalReport.unexpectedGrants(),
                                finalReport.duplicateNotifications(),
                                recovery.toMillis(),
                                total.toMillis(),
                                mealsPerSecond,
                                10_000_000 / Math.max(0.001, mealsPerSecond) / 3600,
                                DATABASE));
        writeAcks();
        log.close();

        assertThat(doneCrashes.get()).isGreaterThanOrEqualTo(crashes);
        assertThat(finalReport.clean()).as(finalReport.line("final")).isTrue();
    }

    /**
     * 복구 뒤 보상 대사({@link RecordRewardReconciler})를 돌리고 다시 대조한다. 운영에서는 매시 돌지만 여기서는 하네스가 만든 모든 식사를 한
     * 번에 본다.
     */
    Report afterRecoveryHook(Report afterRecovery) {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        RecordRewardReconciler.Result result =
                reconciler.reconcile(now.minusDays(1), now.plusMinutes(1));
        EventExecutorIdle.waitFor(eventExecutor);
        sleep(3_000);
        log("RECONCILED " + result);
        Report after = RewardLedger.reconcile(jdbc, acks, FIRST_MEMBER, nextMember.get());
        log(after.line("after-reconcile"));
        return after;
    }

    private void runLane(int lane) {
        Random random = new Random(seed + lane);
        List<Long> members = new ArrayList<>();
        HttpClient http =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(5))
                        .version(HttpClient.Version.HTTP_1_1)
                        .build();
        while (doneCrashes.get() < crashes) {
            int run = plannedRuns.getAndIncrement();
            CrashPoint point = POINTS[run % POINTS.length];
            int hit = 1 + random.nextInt(point == CrashPoint.AFTER_REWARD ? 20 : 60);
            List<Long> fresh = newMembers(10 + random.nextInt(20));
            members.addAll(fresh);
            try {
                long ackedBefore = acks.size();
                boolean crashed = runOnce(lane, run, point, hit, fresh, members, random, http);
                log(
                        "RUN lane=%d run=%d point=%s hit=%d crashed=%s ackedDelta=%d"
                                .formatted(
                                        lane, run, point, hit, crashed, acks.size() - ackedBefore));
                if (crashed) {
                    crashesByPoint.incrementAndGet(point.ordinal());
                    int done = doneCrashes.incrementAndGet();
                    if (done % 25 == 0) {
                        log(
                                "PROGRESS crashes=%d byPoint=%s acked=%d noCrashRuns=%d"
                                        .formatted(
                                                done, byPoint(), acks.size(), noCrashRuns.get()));
                    }
                } else {
                    noCrashRuns.incrementAndGet();
                }
            } catch (Exception e) {
                log(
                        "ERROR lane=%d run=%d %s: %s"
                                .formatted(
                                        lane, run, e.getClass().getSimpleName(), e.getMessage()));
            }
        }
    }

    /** 자식 하나를 띄워 식사를 저장하다 정해진 지점에서 죽인다. 지점에서 죽었으면 참이다. */
    private boolean runOnce(
            int lane,
            int run,
            CrashPoint point,
            int hit,
            List<Long> fresh,
            List<Long> members,
            Random random,
            HttpClient http)
            throws Exception {
        Child child = Child.start(lane, point, hit, reportDir);
        AtomicBoolean stop = new AtomicBoolean();
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        try {
            Instant bootStart = Instant.now();
            Object first =
                    CompletableFuture.anyOf(child.ready, child.crashed).get(180, TimeUnit.SECONDS);
            if (first instanceof Integer port) {
                bootMillis.addAndGet(Duration.between(bootStart, Instant.now()).toMillis());
                boots.incrementAndGet();
                for (int c = 0; c < clients; c++) {
                    long clientSeed = random.nextLong();
                    pool.execute(() -> saveLoop(http, port, fresh, members, clientSeed, stop));
                }
            }
            try {
                child.crashed.get(90, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                log("NO-CRASH lane=%d run=%d point=%s hit=%d".formatted(lane, run, point, hit));
                return false;
            }
            return true;
        } finally {
            child.kill();
            stop.set(true);
            pool.shutdown();
            pool.awaitTermination(30, TimeUnit.SECONDS);
        }
    }

    private void saveLoop(
            HttpClient http,
            int port,
            List<Long> fresh,
            List<Long> members,
            long clientSeed,
            AtomicBoolean stop) {
        Random random = new Random(clientSeed);
        while (!stop.get()) {
            long member;
            if (random.nextBoolean() || members.size() < 2) {
                member = fresh.get(random.nextInt(fresh.size()));
            } else {
                synchronized (members) {
                    member = members.get(random.nextInt(members.size()));
                }
            }
            int grams = 4 * (100 + random.nextInt(551)); // 400g~2,600g, 단백질은 grams/4
            String body =
                    ("{\"clientUuid\":\"%s\",\"clientRevision\":1,\"eatenAt\":\"%s\","
                                    + "\"mealType\":\"LUNCH\",\"items\":[{\"foodId\":%d,\"grams\":%d}]}")
                            .formatted(
                                    UUID.randomUUID(),
                                    OffsetDateTime.now(SEOUL).minusMinutes(5).withNano(0),
                                    chickenId,
                                    grams);
            HttpRequest request =
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/meals"))
                            .timeout(Duration.ofSeconds(15))
                            .header("Content-Type", "application/json")
                            .header(
                                    "Authorization",
                                    "Bearer "
                                            + jwt.createAccessToken(
                                                    new AuthenticatedMember(
                                                            member, MemberRole.USER),
                                                    UUID.randomUUID().toString()))
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build();
            requests.incrementAndGet();
            try {
                HttpResponse<String> response =
                        http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() / 100 == 2) {
                    Matcher matcher = MEAL_ID.matcher(response.body());
                    if (!matcher.find()) {
                        throw new IllegalStateException("저장 응답에 식사 ID가 없다: " + response.body());
                    }
                    acks.add(new Ack(Long.parseLong(matcher.group(1)), member));
                } else {
                    failedRequests.incrementAndGet();
                    if (failedRequests.get() < 20) {
                        log("HTTP %d %s".formatted(response.statusCode(), response.body()));
                    }
                }
            } catch (IOException e) {
                // 서버를 죽이는 중이다. 응답을 받지 못한 저장은 성공으로 세지 않는다
                failedRequests.incrementAndGet();
                if (stop.get()) {
                    return;
                }
                sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** 죽이지 않는 서버를 띄워 처리되지 않은 발행 기록이 모두 처리되거나 멈출 때까지 기다린다. */
    private Duration recover() throws Exception {
        Instant started = Instant.now();
        Child child = Child.start(99, CrashPoint.NONE, 1, reportDir);
        try {
            child.ready.get(180, TimeUnit.SECONDS);
            long deadline = System.currentTimeMillis() + Duration.ofMinutes(75).toMillis();
            long lastLog = 0;
            while (true) {
                long pending =
                        jdbc.queryForObject(
                                "select count(*) from event_publication where processed_at is null"
                                        + " and next_attempt_at is not null",
                                Long.class);
                if (pending == 0) {
                    break;
                }
                if (System.currentTimeMillis() - lastLog > 60_000) {
                    lastLog = System.currentTimeMillis();
                    Timestamp next =
                            jdbc.queryForObject(
                                    "select min(next_attempt_at) from event_publication where processed_at is null"
                                            + " and next_attempt_at is not null",
                                    Timestamp.class);
                    log("RECOVERING pending=%d nextAttemptAt=%s".formatted(pending, next));
                }
                if (System.currentTimeMillis() > deadline) {
                    log("RECOVERY-TIMEOUT pending=%d".formatted(pending));
                    break;
                }
                sleep(2_000);
            }
            // 마지막 처리의 커밋 뒤 전달(알림함)이 끝나도록 잠시 더 둔다
            sleep(10_000);
        } finally {
            child.kill();
        }
        Duration took = Duration.between(started, Instant.now());
        log(
                "RECOVERED elapsedMs=%d stoppedByHandler=%s attemptsHistogram=%s"
                        .formatted(
                                took.toMillis(),
                                jdbc.queryForList(
                                                "select concat(handler_id, '=', count(*)) from event_publication"
                                                        + " where processed_at is null and next_attempt_at is null"
                                                        + " group by handler_id",
                                                String.class)
                                        .toString()
                                        .replace(" ", ""),
                                jdbc.queryForList(
                                                "select concat(attempts, '=', count(*)) from event_publication"
                                                        + " group by attempts order by attempts",
                                                String.class)
                                        .toString()
                                        .replace(" ", "")));
        return took;
    }

    private long seedChicken() {
        jdbc.update(
                "insert into food (source_id, name, kcal_per_100g, carbohydrate_g_per_100g,"
                        + " protein_g_per_100g, fat_g_per_100g, serving_grams, is_active,"
                        + " created_at, updated_at) values ('CH06-CHICKEN', '닭가슴살', 110, 0, 25, 1,"
                        + " 100, true, now(6), now(6))");
        return jdbc.queryForObject(
                "select id from food where source_id = 'CH06-CHICKEN'", Long.class);
    }

    private List<Long> newMembers(int count) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long id = nextMember.getAndIncrement();
            jdbc.update(
                    "insert into member (id, status, role, onboarded_at, created_at, updated_at)"
                            + " values (?, 'ACTIVE', 'USER', ?, now(6), now(6))",
                    id,
                    Timestamp.valueOf(LocalDateTime.now(SEOUL).minusDays(1)));
            ids.add(id);
        }
        return ids;
    }

    private String byPoint() {
        Map<CrashPoint, Long> counts = new EnumMap<>(CrashPoint.class);
        for (CrashPoint point : POINTS) {
            counts.put(point, crashesByPoint.get(point.ordinal()));
        }
        return counts.toString().replace(" ", "");
    }

    private void writeAcks() throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("meal_id,member_id");
        for (Ack ack : acks) {
            lines.add(ack.mealId() + "," + ack.memberId());
        }
        Files.write(reportDir.resolve("acked-meals.csv"), lines, StandardCharsets.UTF_8);
    }

    private synchronized void log(String line) {
        String stamped = LOG_TIME.format(ZonedDateTime.now(SEOUL)) + " " + line;
        log.println(stamped);
        System.out.println(stamped);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 자식 서버 프로세스 하나. 표준 출력에서 준비와 강제 종료 지점 도달을 읽는다. */
    private static final class Child {
        final Process process;
        final CompletableFuture<Integer> ready = new CompletableFuture<>();
        final CompletableFuture<CrashPoint> crashed = new CompletableFuture<>();

        private Child(Process process) {
            this.process = process;
        }

        static Child start(int lane, CrashPoint point, int hit, Path reportDir) throws IOException {
            Path argFile = reportDir.resolve("child-classpath.args");
            synchronized (Child.class) {
                if (!Files.exists(argFile)) {
                    String classpath = System.getProperty("java.class.path").replace("\\", "/");
                    Files.writeString(
                            argFile, "-cp \"" + classpath + "\"\n", StandardCharsets.UTF_8);
                }
            }
            List<String> command = new ArrayList<>();
            command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
            command.add("-Xmx384m");
            command.add("-XX:TieredStopAtLevel=1");
            command.add("@" + argFile.toAbsolutePath());
            command.add("-Dcrash.point=" + point.name());
            command.add("-Dcrash.hit=" + hit);
            command.add(RewardCrashChild.class.getName());
            command.add("--server.port=0");
            command.add("--spring.datasource.url=" + jdbcUrl());
            command.add("--spring.datasource.username=" + USER);
            command.add("--spring.flyway.enabled=true");
            command.add("--spring.jpa.hibernate.ddl-auto=none");
            command.add("--kkugi.event.publication.relay-enabled=true");
            command.add("--logging.level.root=WARN");
            command.add("--logging.structured.format.console=");
            ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
            builder.environment().put("SPRING_DATASOURCE_PASSWORD", PASSWORD);
            Child child = new Child(builder.start());
            Path laneLog = reportDir.resolve("child-lane-" + lane + ".log");
            Thread reader =
                    new Thread(
                            () -> {
                                try (BufferedReader in =
                                                new BufferedReader(
                                                        new InputStreamReader(
                                                                child.process.getInputStream(),
                                                                StandardCharsets.UTF_8));
                                        PrintWriter out =
                                                new PrintWriter(
                                                        Files.newBufferedWriter(
                                                                laneLog,
                                                                StandardCharsets.UTF_8,
                                                                StandardOpenOption.CREATE,
                                                                StandardOpenOption
                                                                        .TRUNCATE_EXISTING))) {
                                    String line;
                                    while ((line = in.readLine()) != null) {
                                        out.println(line);
                                        if (line.startsWith("READY ")) {
                                            child.ready.complete(
                                                    Integer.parseInt(line.substring(6).trim()));
                                        } else if (line.startsWith(CrashPoint.MARKER + " ")) {
                                            child.crashed.complete(
                                                    CrashPoint.valueOf(
                                                            line.substring(
                                                                            CrashPoint.MARKER
                                                                                            .length()
                                                                                    + 1)
                                                                    .trim()));
                                            // 지점에 멈춘 스레드가 다음 줄로 넘어가기 전에 바로 죽인다
                                            child.process.destroyForcibly();
                                        }
                                    }
                                } catch (IOException e) {
                                    throw new UncheckedIOException(e);
                                } finally {
                                    child.ready.completeExceptionally(
                                            new IllegalStateException("자식 서버가 준비 전에 끝났다"));
                                }
                            },
                            "child-reader-" + lane);
            reader.setDaemon(true);
            reader.start();
            return child;
        }

        void kill() throws InterruptedException {
            process.destroyForcibly();
            process.waitFor(30, TimeUnit.SECONDS);
        }
    }
}
