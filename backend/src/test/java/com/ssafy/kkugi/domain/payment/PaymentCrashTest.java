package com.ssafy.kkugi.domain.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.payment.FakeTossServer.Fault;
import com.ssafy.kkugi.domain.payment.application.PaymentOrderService;
import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.io.BufferedReader;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 결제 도중에 서버 프로세스를 강제 종료(SIGKILL)하고, 다른 서버의 정기 작업만으로 돈과 원장과 이용권이 맞춰지는지 본다(ADR-0038).
 *
 * <p>서버는 자식 JVM({@link PaymentCrashChild})이고 결제사는 이 JVM의 {@link FakeTossServer}다. 자식마다 주문 열 건을 동시에
 * 승인하다가 정한 지점에서 죽인다. 시계를 옮기지 않으므로 마지막 복구는 실제 시간만큼 걸린다. {@code ./gradlew paymentExperiment}로 돌린다.
 */
@Tag("paymentExperiment")
@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            // 이 JVM은 주문만 만든다. 승인은 자식 서버가 한다
            "kkugi.payment.mode=TOSS",
            "kkugi.payment.toss.client-key=test_ck_unit",
            "kkugi.payment.toss.secret-key=test_sk_unit"
        })
class PaymentCrashTest {

    private enum Point {
        /** 승인 요청이 결제사에 닿았지만 처리되지 않았다. */
        BEFORE_APPROVAL,
        /** 결제사가 승인했고 서버는 답을 받지 못했다. */
        AFTER_APPROVAL,
        /** 결제가 PAID로 커밋됐고 이용권은 아직 없다. */
        BEFORE_GRANT
    }

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final int CRASHES = 24;
    private static final int LANES = 3;
    private static final int ORDERS_PER_CRASH = 10;
    private static final long PRICE = PaymentProduct.AI_ROUTINE_5.getAmount();
    private static final long FIRST_MEMBER = 8_000_000L;
    private static final Path REPORT_DIR = Path.of("build/reports/payment-experiment");

    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService jwt;
    @Autowired PaymentOrderService orders;

    private final AtomicInteger nextMember = new AtomicInteger();
    private final Map<Point, AtomicInteger> crashes = new ConcurrentHashMap<>();
    private final HttpClient http =
            HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @Test
    void 결제_도중에_서버를_죽여도_돈과_원장과_이용권이_맞는다() throws Exception {
        Files.createDirectories(REPORT_DIR);
        try (FakeTossServer toss = new FakeTossServer()) {
            toss.latency(100);
            Map<String, Runnable> before = new ConcurrentHashMap<>();
            Map<String, Runnable> after = new ConcurrentHashMap<>();
            Set<String> dropped = ConcurrentHashMap.newKeySet();
            toss.beforeApproval(orderNo -> run(before.remove(orderNo)));
            toss.afterApproval(orderNo -> run(after.remove(orderNo)));
            toss.faults(orderNo -> dropped.remove(orderNo) ? Fault.DROP : Fault.NONE);

            try (ExecutorService lanes = Executors.newFixedThreadPool(LANES)) {
                List<Future<?>> runs = new ArrayList<>();
                for (int i = 0; i < CRASHES; i++) {
                    Point point = Point.values()[i % Point.values().length];
                    runs.add(
                            lanes.submit(
                                    () -> {
                                        crashOnce(toss, point, before, after, dropped);
                                        return null;
                                    }));
                }
                for (Future<?> run : runs) {
                    run.get();
                }
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("problem", "crash");
            result.put("crashes", CRASHES);
            crashes.forEach((point, count) -> result.put("crashes_" + point, count.get()));
            result.put("orders", nextMember.get());
            result.put("statusAfterCrashes", statuses());
            result.put(
                    "paidWithoutPassAfterCrashes",
                    jdbc.queryForObject(
                            "select count(*) from payment_order o where status = 'PAID' and not exists"
                                    + " (select 1 from ai_routine_pass p where p.member_id = o.member_id)",
                            Integer.class));

            Instant start = Instant.now();
            try (Child recovering = Child.start(toss, 0)) {
                recovering.ready.get(120, TimeUnit.SECONDS);
                while (unfinished() > 0 && Duration.between(start, Instant.now()).toMinutes() < 8) {
                    Thread.sleep(500);
                }
            }
            result.put("recoverySeconds", Duration.between(start, Instant.now()).toSeconds());
            result.put("unfinished", unfinished());
            result.put("statusAfterRecovery", statuses());
            compare(toss, result);
            Files.writeString(
                    REPORT_DIR.resolve("results.jsonl"),
                    new ObjectMapper().writeValueAsString(result) + "\n",
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
            assertThat(result)
                    .containsEntry("unfinished", 0)
                    .containsEntry("moneyOnlyOrders", 0)
                    .containsEntry("paidWithoutMoney", 0)
                    .containsEntry("approvedTwice", 0)
                    .containsEntry("wrongLedgerRows", 0)
                    .containsEntry("wrongPassBalance", 0);
        }
    }

    private void crashOnce(
            FakeTossServer toss,
            Point point,
            Map<String, Runnable> before,
            Map<String, Runnable> after,
            Set<String> dropped)
            throws Exception {
        CompletableFuture<Void> reached = new CompletableFuture<>();
        try (Child child = Child.start(toss, point == Point.BEFORE_GRANT ? 5 : 0)) {
            int port = child.ready.get(120, TimeUnit.SECONDS);
            List<Long> members = new ArrayList<>();
            List<String> orderNos = new ArrayList<>();
            for (int i = 0; i < ORDERS_PER_CRASH; i++) {
                long member = FIRST_MEMBER + nextMember.getAndIncrement();
                jdbc.update(
                        "insert into member (id, status, role, onboarded_at, created_at, updated_at)"
                                + " values (?, 'ACTIVE', 'USER', ?, now(6), now(6))",
                        member,
                        Timestamp.valueOf(LocalDateTime.now().minusDays(1)));
                members.add(member);
                orderNos.add(
                        orders.create(member, UUID.randomUUID(), PaymentProduct.AI_ROUTINE_5)
                                .orderNo());
            }
            Runnable kill =
                    () -> {
                        child.close();
                        reached.complete(null);
                    };
            String target = orderNos.get(ORDERS_PER_CRASH / 2);
            switch (point) {
                case BEFORE_APPROVAL -> {
                    dropped.add(target);
                    before.put(target, kill);
                }
                case AFTER_APPROVAL -> after.put(target, kill);
                case BEFORE_GRANT -> child.granting.thenRun(kill);
            }
            for (int i = 0; i < ORDERS_PER_CRASH; i++) {
                String body =
                        "{\"paymentKey\":\"%s\",\"amount\":%d}"
                                .formatted(toss.authorize(orderNos.get(i), PRICE), PRICE);
                String token =
                        jwt.createAccessToken(
                                new AuthenticatedMember(members.get(i), MemberRole.USER),
                                UUID.randomUUID().toString());
                // 서버가 죽으면 응답이 오지 않는다. 결과는 결제사와 DB에서만 본다
                http.sendAsync(
                        HttpRequest.newBuilder(
                                        URI.create(
                                                "http://127.0.0.1:%d/api/v1/payments/orders/%s/confirm"
                                                        .formatted(port, orderNos.get(i))))
                                .header("Content-Type", "application/json")
                                .header("Authorization", "Bearer " + token)
                                .POST(HttpRequest.BodyPublishers.ofString(body))
                                .build(),
                        HttpResponse.BodyHandlers.discarding());
                Thread.sleep(15);
            }
            reached.get(30, TimeUnit.SECONDS);
            crashes.computeIfAbsent(point, p -> new AtomicInteger()).incrementAndGet();
        }
    }

    private int unfinished() {
        return jdbc.queryForObject(
                "select (select count(*) from payment_order where status in ('CONFIRMING', 'UNKNOWN'))"
                        + " + (select count(*) from event_publication where processed_at is null)",
                Integer.class);
    }

    private Map<String, Integer> statuses() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        jdbc.query(
                "select status, count(*) from payment_order group by status order by status",
                rs -> {
                    counts.put(rs.getString(1), rs.getInt(2));
                });
        return counts;
    }

    /** 결제사가 승인한 거래를 정답으로 두고 주문, 원장, 이용권을 하나씩 맞춘다. */
    private void compare(FakeTossServer toss, Map<String, Object> result) {
        List<String> held = toss.heldApprovals();
        Set<String> paid = new HashSet<>();
        Map<String, Integer> wrong = new HashMap<>();
        jdbc.query(
                "select o.order_no, o.status, o.member_id,"
                        + " (select count(*) from payment_ledger_entry l where l.payment_order_id = o.id) ledger,"
                        + " (select coalesce(sum(p.balance), 0) from ai_routine_pass p where p.member_id = o.member_id) passes"
                        + " from payment_order o",
                rs -> {
                    boolean isPaid = rs.getString("status").equals("PAID");
                    if (isPaid) {
                        paid.add(rs.getString("order_no"));
                    }
                    if (rs.getInt("ledger") != (isPaid ? 1 : 0)) {
                        wrong.merge("ledger", 1, Integer::sum);
                    }
                    if (rs.getInt("passes") != (isPaid ? 5 : 0)) {
                        wrong.merge("passes", 1, Integer::sum);
                    }
                });
        result.put("approvals", held.size());
        result.put("moneyOnlyOrders", (int) held.stream().filter(o -> !paid.contains(o)).count());
        result.put("paidWithoutMoney", (int) paid.stream().filter(o -> !held.contains(o)).count());
        result.put("approvedTwice", held.size() - new HashSet<>(held).size());
        result.put("wrongLedgerRows", wrong.getOrDefault("ledger", 0));
        result.put("wrongPassBalance", wrong.getOrDefault("passes", 0));
    }

    private static void run(Runnable hook) {
        if (hook != null) {
            hook.run();
        }
    }

    /** 자식 서버 프로세스 하나. 닫으면 정리할 틈을 주지 않고 죽인다. */
    private record Child(
            Process process, CompletableFuture<Integer> ready, CompletableFuture<Void> granting)
            implements AutoCloseable {

        static Child start(FakeTossServer toss, int stopBeforeGrant) throws IOException {
            Path args = Files.createTempFile("payment-crash", ".args");
            Files.writeString(args, "-cp \"" + System.getProperty("java.class.path") + "\"\n");
            List<String> command =
                    List.of(
                            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                            "-Xmx384m",
                            "-XX:TieredStopAtLevel=1",
                            "@" + args.toAbsolutePath(),
                            "-Dcrash.grant=" + stopBeforeGrant,
                            PaymentCrashChild.class.getName(),
                            "--server.port=0",
                            "--spring.datasource.url=" + MYSQL.getJdbcUrl(),
                            "--spring.datasource.username=" + MYSQL.getUsername(),
                            "--spring.jpa.hibernate.ddl-auto=none",
                            "--kkugi.event.publication.relay-enabled=true",
                            "--kkugi.payment.scheduler-enabled=true",
                            "--kkugi.payment.mode=TOSS",
                            "--kkugi.payment.toss.base-url=" + toss.baseUrl(),
                            "--kkugi.payment.toss.client-key=test_ck_unit",
                            "--kkugi.payment.toss.secret-key=test_sk_unit",
                            "--logging.level.root=WARN",
                            "--logging.structured.format.console=");
            ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
            builder.environment().put("SPRING_DATASOURCE_PASSWORD", MYSQL.getPassword());
            Child child =
                    new Child(
                            builder.start(), new CompletableFuture<>(), new CompletableFuture<>());
            Thread.ofPlatform().daemon().start(child::read);
            return child;
        }

        private void read() {
            StringBuilder tail = new StringBuilder();
            try (BufferedReader in = process.inputReader(StandardCharsets.UTF_8)) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.startsWith(PaymentCrashChild.READY)) {
                        ready.complete(
                                Integer.parseInt(
                                        line.substring(PaymentCrashChild.READY.length()).trim()));
                    } else if (line.equals(PaymentCrashChild.GRANTING)) {
                        granting.complete(null);
                    } else if (tail.length() < 4_000) {
                        tail.append(line).append('\n');
                    }
                }
            } catch (IOException e) {
                // 죽인 프로세스의 출력은 끊긴다
            } finally {
                ready.completeExceptionally(new IllegalStateException("자식 서버가 준비 전에 끝났다\n" + tail));
            }
        }

        @Override
        public void close() {
            process.destroyForcibly();
            try {
                process.waitFor(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
