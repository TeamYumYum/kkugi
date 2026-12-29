package com.ssafy.kkugi.domain.payment.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.payment.FakeTossServer.Fault;
import com.ssafy.kkugi.domain.payment.PaymentFixtures;
import com.ssafy.kkugi.domain.payment.model.PaymentOrder;
import com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus;
import com.ssafy.kkugi.domain.workout.application.AiRoutinePassService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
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
 * 결제 플랜 T8·T9·T13. 여러 요청과 경로가 같은 주문이나 이용권을 다툴 때를 실제 MySQL의 잠금과 유일 키로 본다. 스키마는 Flyway로 만들므로 마이그레이션과
 * entity가 맞는지도 함께 본다. Docker가 필요해 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@TestPropertySource(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "spring.datasource.hikari.maximum-pool-size=10"
        })
class PaymentConcurrencyIT extends PaymentFixtures {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Autowired PaymentSettlementService settlement;
    @Autowired PaymentGateway gateway;
    @Autowired AiRoutinePassService passes;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void 같은_주문을_50개_요청이_동시에_승인해도_승인과_지급은_한_번이다() throws Exception {
        TOSS.latency(200);
        String orderNo = order(A).orderNo();
        String key = TOSS.authorize(orderNo, PRICE);

        List<PaymentOrderView> views =
                together(50, i -> () -> confirms.confirm(A, orderNo, key, PRICE));

        assertThat(views)
                .extracting(PaymentOrderView::status)
                .containsOnly(PaymentOrderStatus.CONFIRMING, PaymentOrderStatus.PAID);
        assertThat(TOSS.confirmRequests()).isEqualTo(1);
        assertPaidOnce(orderNo);
    }

    @Test
    void 승인_웹훅_복구_대사가_같은_주문을_동시에_확정해도_한_번이다() throws Exception {
        for (int round = 0; round < 20; round++) {
            clearRound();
            TOSS.faults(orderNo -> Fault.APPROVE_THEN_DROP);
            String orderNo = order(A).orderNo();
            confirms.confirm(A, orderNo, TOSS.authorize(orderNo, PRICE), PRICE);
            assertThat(orderStatus(orderNo)).isEqualTo("UNKNOWN");
            PaymentOrder order = settlement.findByOrderNo(orderNo).orElseThrow();
            PaymentGateway.Payment payment =
                    ((PaymentGateway.LookupResult.Found) gateway.find(order.getPaymentKey()))
                            .payment();
            clock.advance(Duration.ofSeconds(6));

            PaymentSettlementSource[] sources = PaymentSettlementSource.values();
            together(
                    16,
                    i ->
                            () ->
                                    switch (sources[i % sources.length]) {
                                        case RECOVERY -> recovery.recoverDue();
                                        case RECONCILIATION ->
                                                settlement.settle(
                                                        order.getId(),
                                                        payment,
                                                        PaymentSettlementSource.RECONCILIATION);
                                        case CONFIRM, WEBHOOK ->
                                                settlement.settle(
                                                        order.getId(),
                                                        payment,
                                                        sources[i % sources.length]);
                                    });

            assertPaidOnce(orderNo);
        }
    }

    @Test
    void 이용권보다_많은_작업이_동시에_써도_잔액만큼만_쓴다() throws Exception {
        passes.grant(A, 38_950L, 3);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        List<Boolean> used =
                together(20, i -> () -> tx.execute(status -> passes.use(A, 700_000L + i)));

        assertThat(used).filteredOn(Boolean.TRUE::equals).hasSize(3);
        assertThat(passes.balance(A)).isZero();
    }

    @Test
    void 첫_지급_두_건이_동시에_와도_둘_다_남는다() throws Exception {
        // 진 쪽은 예외로 롤백되고, 발행 기록이 다시 전달하는 것처럼 한 번 더 부른다
        together(
                2,
                i ->
                        () -> {
                            for (int attempt = 0; ; attempt++) {
                                try {
                                    passes.grant(A, 38_960L + i, 5);
                                    return attempt;
                                } catch (RuntimeException e) {
                                    if (attempt == 3) {
                                        throw e;
                                    }
                                }
                            }
                        });

        assertThat(passes.balance(A)).isEqualTo(10);
    }

    @Test
    void 처음_사는_회원들이_동시에_결제해도_지급이_데드락에_걸리지_않는다() throws Exception {
        // 없는 줄에 대한 UPDATE가 갭 잠금을 남기면 이어지는 INSERT끼리 서로 기다린다
        for (int round = 0; round < 10; round++) {
            long first = 39_000L + round * 100;
            together(
                    20,
                    i ->
                            () -> {
                                passes.grant(first + i, first + i, 5);
                                return true;
                            });
        }

        assertThat(jdbc.queryForObject("select count(*) from ai_routine_pass", Integer.class))
                .isEqualTo(200);
    }

    private void assertPaidOnce(String orderNo) {
        assertThat(orderStatus(orderNo)).isEqualTo("PAID");
        assertThat(TOSS.approvals()).containsExactly(orderNo);
        assertThat(ledgerRows()).isEqualTo(1);
        assertThat(passes(A)).isEqualTo(5);
    }

    private void clearRound() {
        passes(A);
        TOSS.reset();
        jdbc.update("delete from payment_ledger_entry");
        jdbc.update("delete from payment_order");
        jdbc.update("delete from ai_routine_pass_entry");
        jdbc.update("delete from ai_routine_pass");
    }

    /** 모두 준비된 뒤 한꺼번에 시작한다. */
    private static <T> List<T> together(int count, IntFunction<Callable<T>> task) throws Exception {
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(count)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                Callable<T> call = task.apply(i);
                futures.add(
                        pool.submit(
                                () -> {
                                    ready.countDown();
                                    go.await();
                                    return call.call();
                                }));
            }
            ready.await();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        }
    }
}
