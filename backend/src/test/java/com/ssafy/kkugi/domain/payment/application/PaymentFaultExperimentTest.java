package com.ssafy.kkugi.domain.payment.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.payment.FakeTossServer.Fault;
import com.ssafy.kkugi.domain.payment.PaymentFixtures;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmCommand;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmResult;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmResult.Approved;
import com.ssafy.kkugi.domain.payment.application.PaymentReconciliationService.Report;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 결제 고장 주입 실험(결제 플랜 4장). 운영에서 난 사고가 아니라 고장을 일부러 넣어 대안을 비교한다. 비교하는 대안은 이 클래스에만 있고 운영 코드에는 없다.
 *
 * <p>{@code ./gradlew paymentExperiment}로 돌린다. 결과 한 줄이 JSON 하나로 {@code
 * build/reports/payment-experiment/results.jsonl}에 쌓인다.
 */
@Tag("paymentExperiment")
@Testcontainers
@TestPropertySource(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            // 부하 때문에 바로 전달하지 못한 이벤트를 운영처럼 릴레이가 다시 전달한다
            "kkugi.event.publication.relay-enabled=true",
            "spring.datasource.hikari.maximum-pool-size=10",
            "kkugi.payment.toss.confirm-read-timeout=300ms",
            "logging.level.com.ssafy.kkugi.domain.payment=ERROR"
        })
class PaymentFaultExperimentTest extends PaymentFixtures {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final int ORDERS = 1_000;
    private static final int CLIENTS = 50;
    private static final int ROUNDS = 100;
    private static final long FIRST_MEMBER = 9_000_000L;
    private static final Path REPORT = Path.of("build/reports/payment-experiment/results.jsonl");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired PaymentGateway gateway;
    @Autowired PaymentSettlementService settlement;
    @Autowired HikariDataSource dataSource;
    @Autowired PlatformTransactionManager transactionManager;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void experimentTables() {
        // 유일 키가 없는 표다. 흔한 구현이 몇 번 지급하는지 그대로 센다
        jdbc.execute("drop table if exists exp_order");
        jdbc.execute("drop table if exists exp_grant");
        jdbc.execute(
                "create table exp_order (order_no varchar(64) primary key, status varchar(20) not null)");
        jdbc.execute(
                "create table exp_grant (id bigint auto_increment primary key, order_no varchar(64) not null)");
    }

    // ---- 문제 1. 승인 결과를 모르는 결제 ----

    private enum UnknownStrategy {
        /** 예외가 나면 실패로 저장한다. 회원은 실패 화면을 보고 다시 산다. */
        FAIL,
        /** 예외가 나면 바로 취소를 부르고(세 번까지) 실패로 저장한다. */
        CANCEL,
        /** 채택안. 모르는 채로 두고 조회와 같은 멱등키 재승인으로 정한다. */
        PRESERVE_AND_CHECK
    }

    @Test
    void 문제1_승인_결과를_모르는_결제() throws Exception {
        for (Fault fault :
                List.of(
                        Fault.APPROVE_THEN_DROP,
                        Fault.APPROVE_THEN_STALL,
                        Fault.APPROVE_LATE,
                        Fault.APPROVE_THEN_500,
                        Fault.DROP)) {
            for (UnknownStrategy strategy : UnknownStrategy.values()) {
                Map<String, Object> result = unknownApproval(fault, strategy);
                if (strategy == UnknownStrategy.PRESERVE_AND_CHECK) {
                    assertThat(result)
                            .containsEntry("moneyOnlyOrders", 0)
                            .containsEntry("chargedTwice", 0)
                            .containsEntry("lostSales", 0)
                            .containsEntry("passMismatch", 0);
                }
            }
        }
    }

    private Map<String, Object> unknownApproval(Fault fault, UnknownStrategy strategy)
            throws Exception {
        waitForDelivery();
        clearPayments();
        TOSS.stall(600);
        TOSS.followUpDropRate(0.2);
        String[] created = new String[ORDERS];
        String[] authorized = new String[ORDERS];
        inParallel(
                ORDERS,
                i -> {
                    created[i] = order(FIRST_MEMBER + i).orderNo();
                    authorized[i] = TOSS.authorize(created[i], PRICE);
                });
        List<String> orderNos = List.of(created);
        List<String> keys = List.of(authorized);
        // 주문마다 첫 승인 요청에만 고장을 낸다. 클라이언트가 스스로 다시 보낸 요청은 정상으로 처리한다
        Set<String> faulted = ConcurrentHashMap.newKeySet();
        Set<String> targets = new HashSet<>(orderNos);
        TOSS.faults(
                orderNo -> targets.contains(orderNo) && faulted.add(orderNo) ? fault : Fault.NONE);
        AtomicInteger boughtAgain = new AtomicInteger();

        inParallel(
                ORDERS,
                i -> {
                    long member = FIRST_MEMBER + i;
                    if (strategy == UnknownStrategy.PRESERVE_AND_CHECK) {
                        confirms.confirm(member, orderNos.get(i), keys.get(i), PRICE);
                        return;
                    }
                    boolean paid = payOrFail(member, orderNos.get(i), keys.get(i), strategy);
                    if (!paid) {
                        String again = order(member).orderNo();
                        String key = TOSS.authorize(again, PRICE);
                        payOrFail(member, again, key, strategy);
                        boughtAgain.incrementAndGet();
                    }
                });

        List<Integer> resolvedAfterSeconds = new ArrayList<>();
        if (strategy == UnknownStrategy.PRESERVE_AND_CHECK) {
            int paidBefore = paidOrders();
            for (int i = 0; i < paidBefore; i++) {
                resolvedAfterSeconds.add(0);
            }
            for (int tick = 1; paidBefore < ORDERS && tick <= 1_000; tick++) {
                recoverAfter(Duration.ofSeconds(5));
                int paid = paidOrders();
                for (int i = paidBefore; i < paid; i++) {
                    resolvedAfterSeconds.add(tick * 5);
                }
                paidBefore = paid;
            }
        } else {
            // 늦게 도착하는 승인까지 결제사에 반영되기를 기다린다
            Thread.sleep(1_000);
        }
        waitForDelivery();

        Set<String> paid =
                new HashSet<>(
                        jdbc.queryForList(
                                "select order_no from payment_order where status = 'PAID'",
                                String.class));
        List<String> held = TOSS.heldApprovals();
        Map<String, Long> memberByOrder = new ConcurrentHashMap<>();
        jdbc.query(
                "select order_no, member_id from payment_order",
                rs -> {
                    memberByOrder.put(rs.getString(1), rs.getLong(2));
                });
        Map<Long, Integer> chargesByMember = new LinkedHashMap<>();
        held.forEach(o -> chargesByMember.merge(memberByOrder.get(o), 1, Integer::sum));
        int passes =
                jdbc.queryForObject(
                        "select coalesce(sum(balance), 0) from ai_routine_pass", Integer.class);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("problem", 1);
        result.put("fault", fault.name());
        result.put("strategy", strategy.name());
        result.put("orders", ORDERS);
        result.put("moneyOnlyOrders", (int) held.stream().filter(o -> !paid.contains(o)).count());
        result.put(
                "chargedTwice", (int) chargesByMember.values().stream().filter(c -> c > 1).count());
        result.put("lostSales", ORDERS - (int) chargesByMember.keySet().stream().count());
        result.put("boughtAgain", boughtAgain.get());
        result.put("passMismatch", paid.size() * 5 - passes);
        if (strategy == UnknownStrategy.PRESERVE_AND_CHECK) {
            result.put("resolvedP50Seconds", percentile(resolvedAfterSeconds, 50));
            result.put("resolvedP95Seconds", percentile(resolvedAfterSeconds, 95));
        }
        report(result);
        return result;
    }

    /** 흔한 구현. 답을 못 받으면 실패로 저장한다. 이미 확정하는 쪽은 채택안과 같은 저장 코드를 쓴다. */
    private boolean payOrFail(
            long member, String orderNo, String paymentKey, UnknownStrategy strategy) {
        var order = settlement.beginConfirm(member, orderNo, paymentKey, PRICE).order();
        ConfirmResult result =
                gateway.confirm(
                        new ConfirmCommand(paymentKey, orderNo, PRICE, order.idempotencyKey()));
        if (result instanceof Approved approved) {
            return settlement.settle(
                    order.getId(), approved.payment(), PaymentSettlementSource.CONFIRM);
        }
        if (strategy == UnknownStrategy.CANCEL) {
            for (int attempt = 0; attempt < 3 && !cancel(paymentKey); attempt++) {
                // 취소가 성공할 때까지 세 번 부른다
            }
        }
        settlement.fail(order.getId(), "UNKNOWN_AS_FAILED");
        return false;
    }

    private boolean cancel(String paymentKey) {
        try {
            HttpResponse<Void> response =
                    http.send(
                            HttpRequest.newBuilder(
                                            URI.create(
                                                    TOSS.baseUrl()
                                                            + "/v1/payments/"
                                                            + paymentKey
                                                            + "/cancel"))
                                    .timeout(Duration.ofMillis(300))
                                    .POST(HttpRequest.BodyPublishers.noBody())
                                    .build(),
                            HttpResponse.BodyHandlers.discarding());
            return response.statusCode() == 200;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private int paidOrders() {
        return jdbc.queryForObject(
                "select count(*) from payment_order where status = 'PAID'", Integer.class);
    }

    // ---- 문제 2. 같은 결제의 중복 처리 ----

    private enum DuplicateStrategy {
        /** 읽고, 승인하고, 저장한다. */
        CHECK_THEN_ACT,
        /** 위와 같고 결제사 멱등키만 더한다. */
        CHECK_THEN_ACT_WITH_KEY,
        /** 주문 행을 잠근 채로 승인을 기다린다. */
        PESSIMISTIC_LOCK,
        /** 채택안. 조건부 UPDATE로 선점하고 트랜잭션 밖에서 승인한다. */
        CLAIM
    }

    @Test
    void 문제2_같은_주문을_동시에_50번_승인() throws Exception {
        for (DuplicateStrategy strategy : DuplicateStrategy.values()) {
            clearPayments();
            jdbc.update("delete from exp_order");
            jdbc.update("delete from exp_grant");
            TOSS.latency(100);
            int wrongStatus = 0;
            List<Long> latencies = Collections.synchronizedList(new ArrayList<>());
            for (int round = 0; round < ROUNDS; round++) {
                long member = FIRST_MEMBER + round;
                String orderNo = order(member).orderNo();
                jdbc.update("insert into exp_order values (?, 'READY')", orderNo);
                String key = TOSS.authorize(orderNo, PRICE);
                inParallel(
                        CLIENTS,
                        i -> {
                            long start = System.nanoTime();
                            pay(strategy, member, orderNo, key);
                            latencies.add((System.nanoTime() - start) / 1_000_000);
                        });
                String status =
                        strategy == DuplicateStrategy.CLAIM
                                ? orderStatus(orderNo)
                                : jdbc.queryForObject(
                                        "select status from exp_order where order_no = ?",
                                        String.class,
                                        orderNo);
                wrongStatus += status.equals("PAID") ? 0 : 1;
            }
            waitForDelivery();
            String grants =
                    strategy == DuplicateStrategy.CLAIM
                            ? "select count(*) from ai_routine_pass_entry where entry_type = 'GRANT'"
                            : "select count(*) from exp_grant";
            int granted = jdbc.queryForObject(grants, Integer.class);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("problem", 2);
            result.put("strategy", strategy.name());
            result.put("orders", ROUNDS);
            result.put("requestsPerOrder", CLIENTS);
            result.put("providerCalls", TOSS.confirmRequests());
            result.put("approvals", TOSS.approvals().size());
            result.put("grants", granted);
            result.put("ordersNotPaid", wrongStatus);
            result.put("responseP95Millis", percentile(latencies, 95));
            report(result);
            if (strategy == DuplicateStrategy.CLAIM) {
                assertThat(result)
                        .containsEntry("providerCalls", ROUNDS)
                        .containsEntry("grants", ROUNDS)
                        .containsEntry("ordersNotPaid", 0);
            }
        }
    }

    @Test
    void 문제2_결제사가_느릴_때_다른_요청의_DB_대기() throws Exception {
        for (DuplicateStrategy strategy :
                List.of(DuplicateStrategy.PESSIMISTIC_LOCK, DuplicateStrategy.CLAIM)) {
            clearPayments();
            jdbc.update("delete from exp_order");
            jdbc.update("delete from exp_grant");
            TOSS.latency(200);
            int count = 500;
            List<String> orderNos = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                String orderNo = order(FIRST_MEMBER + i).orderNo();
                jdbc.update("insert into exp_order values (?, 'READY')", orderNo);
                orderNos.add(orderNo);
                keys.add(TOSS.authorize(orderNo, PRICE));
            }
            List<Long> probes = Collections.synchronizedList(new ArrayList<>());
            AtomicInteger maxWaiting = new AtomicInteger();
            long start = System.nanoTime();
            long elapsed;
            // 결제와 관계없는 조회를 앞 조회의 완료와 무관하게 20ms마다 하나씩 보낸다. 차례로 보내면 막힌 동안의 표본이 빠진다
            try (ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
                    ExecutorService readers = Executors.newVirtualThreadPerTaskExecutor()) {
                timer.scheduleAtFixedRate(
                        () -> {
                            long sent = System.nanoTime();
                            maxWaiting.accumulateAndGet(
                                    dataSource.getHikariPoolMXBean().getThreadsAwaitingConnection(),
                                    Math::max);
                            readers.execute(
                                    () -> {
                                        jdbc.queryForObject("select 1", Integer.class);
                                        probes.add((System.nanoTime() - sent) / 1_000_000);
                                    });
                        },
                        0,
                        20,
                        TimeUnit.MILLISECONDS);
                inParallel(
                        count, i -> pay(strategy, FIRST_MEMBER + i, orderNos.get(i), keys.get(i)));
                elapsed = (System.nanoTime() - start) / 1_000_000;
                timer.shutdownNow();
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("problem", "2-connections");
            result.put("strategy", strategy.name());
            result.put("orders", count);
            result.put("clients", CLIENTS);
            result.put("poolSize", 10);
            result.put("providerLatencyMillis", 200);
            result.put("elapsedMillis", elapsed);
            result.put("unrelatedQueryP50Millis", percentile(probes, 50));
            result.put("unrelatedQueryP95Millis", percentile(probes, 95));
            result.put("maxWaitingThreads", maxWaiting.get());
            report(result);
        }
    }

    private void pay(DuplicateStrategy strategy, long member, String orderNo, String key) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        switch (strategy) {
            case CLAIM -> confirms.confirm(member, orderNo, key, PRICE);
            case PESSIMISTIC_LOCK ->
                    tx.executeWithoutResult(
                            status -> {
                                String current =
                                        jdbc.queryForObject(
                                                "select status from exp_order where order_no = ? for update",
                                                String.class,
                                                orderNo);
                                if (!current.equals("PAID")) {
                                    save(orderNo, call(orderNo, key, "confirm-" + orderNo));
                                }
                            });
            case CHECK_THEN_ACT, CHECK_THEN_ACT_WITH_KEY -> {
                String current =
                        jdbc.queryForObject(
                                "select status from exp_order where order_no = ?",
                                String.class,
                                orderNo);
                if (current.equals("PAID")) {
                    return;
                }
                // 멱등키를 쓰지 않는 구현은 요청마다 다른 키를 보낸 것과 같다
                String idempotencyKey =
                        strategy == DuplicateStrategy.CHECK_THEN_ACT
                                ? UUID.randomUUID().toString()
                                : "confirm-" + orderNo;
                ConfirmResult result = call(orderNo, key, idempotencyKey);
                tx.executeWithoutResult(status -> save(orderNo, result));
            }
        }
    }

    private ConfirmResult call(String orderNo, String key, String idempotencyKey) {
        return gateway.confirm(new ConfirmCommand(key, orderNo, PRICE, idempotencyKey));
    }

    private void save(String orderNo, ConfirmResult result) {
        boolean approved = result instanceof Approved;
        jdbc.update(
                "update exp_order set status = ? where order_no = ?",
                approved ? "PAID" : "FAILED",
                orderNo);
        if (approved) {
            jdbc.update("insert into exp_grant (order_no) values (?)", orderNo);
        }
    }

    // ---- 문제 3. 결제사와 내부 기록의 불일치 ----

    @Test
    void 문제3_불일치를_섞은_대사() throws Exception {
        int each = 25;
        int normal = 900;
        String[] orderNos = new String[normal + each * 3];
        inParallel(
                orderNos.length,
                i -> {
                    long member = FIRST_MEMBER + i;
                    orderNos[i] = order(member).orderNo();
                    confirms.confirm(
                            member, orderNos[i], TOSS.authorize(orderNos[i], PRICE), PRICE);
                });
        // 부하 때문에 시간 제한에 걸린 주문이 있으면 복구로 먼저 정한다
        for (int tick = 0; tick < 20 && paidOrders() < orderNos.length; tick++) {
            recoverAfter(Duration.ofSeconds(5));
        }
        assertThat(paidOrders()).isEqualTo(orderNos.length);
        for (int i = 0; i < each; i++) {
            TOSS.forget(orderNos[normal + i]);
            TOSS.changeAmount(orderNos[normal + each + i], PRICE - 1_000);
            TOSS.cancelOutside(
                    jdbc.queryForObject(
                            "select payment_key from payment_order where order_no = ?",
                            String.class,
                            orderNos[normal + each * 2 + i]));
            TOSS.approveOutside(order(FIRST_MEMBER + 5_000 + i).orderNo(), PRICE);
        }

        long start = System.nanoTime();
        Report first =
                reconciliation.reconcile(clock.now().minusHours(1), clock.now().plusHours(1));
        long elapsed = (System.nanoTime() - start) / 1_000_000;
        Report second =
                reconciliation.reconcile(clock.now().minusHours(1), clock.now().plusHours(1));
        waitForDelivery();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("problem", 3);
        result.put("normal", normal);
        result.put("injectedPerType", each);
        result.put("transactions", first.transactions());
        jdbc.query(
                "select issue_type, count(*), sum(resolved_at is not null) from payment_reconciliation_issue group by issue_type order by issue_type",
                rs -> {
                    result.put(rs.getString(1), rs.getInt(2));
                    result.put(rs.getString(1) + "_repaired", rs.getInt(3));
                });
        Set<String> normalOrders = new HashSet<>(List.of(orderNos));
        for (int i = normal; i < orderNos.length; i++) {
            normalOrders.remove(orderNos[i]);
        }
        result.put(
                "falsePositives",
                (int)
                        jdbc
                                .queryForList(
                                        "select order_no from payment_reconciliation_issue",
                                        String.class)
                                .stream()
                                .filter(normalOrders::contains)
                                .count());
        result.put("foundAgain", second.found());
        result.put("elapsedMillis", elapsed);
        result.put(
                "repairedMembersWithPass",
                jdbc.queryForObject(
                        "select count(*) from ai_routine_pass where member_id >= ? and balance = 5",
                        Integer.class,
                        FIRST_MEMBER + 5_000));
        report(result);
        assertThat(result)
                .containsEntry("INTERNAL_MISSING", each)
                .containsEntry("INTERNAL_MISSING_repaired", each)
                .containsEntry("PROVIDER_MISSING", each)
                .containsEntry("AMOUNT_MISMATCH", each)
                .containsEntry("CANCEL_MISMATCH", each)
                .containsEntry("falsePositives", 0)
                .containsEntry("foundAgain", 0)
                .containsEntry("repairedMembersWithPass", each);
    }

    private void waitForDelivery() throws InterruptedException {
        for (int i = 0; i < 600; i++) {
            if (jdbc.queryForObject(
                            "select count(*) from event_publication where processed_at is null",
                            Integer.class)
                    == 0) {
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("발행 기록이 모두 처리되지 않았다");
    }

    private static void inParallel(int count, IntConsumer task) throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(CLIENTS)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                futures.add(
                        pool.submit(
                                () -> {
                                    go.await();
                                    task.accept(index);
                                    return null;
                                }));
            }
            go.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        }
    }

    private static <N extends Number> long percentile(List<N> values, int percent) {
        if (values.isEmpty()) {
            return -1;
        }
        List<Long> sorted = values.stream().map(Number::longValue).sorted().toList();
        return sorted.get((int) Math.ceil(sorted.size() * percent / 100.0) - 1);
    }

    private static void report(Map<String, Object> result) throws IOException {
        Files.createDirectories(REPORT.getParent());
        Files.writeString(
                REPORT,
                JSON.writeValueAsString(result) + "\n",
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);
    }
}
