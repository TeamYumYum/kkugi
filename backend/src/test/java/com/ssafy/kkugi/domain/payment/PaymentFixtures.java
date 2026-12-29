package com.ssafy.kkugi.domain.payment;

import com.ssafy.kkugi.domain.payment.PaymentTestConfig.MovablePaymentClock;
import com.ssafy.kkugi.domain.payment.application.PaymentConfirmService;
import com.ssafy.kkugi.domain.payment.application.PaymentOrderService;
import com.ssafy.kkugi.domain.payment.application.PaymentOrderView;
import com.ssafy.kkugi.domain.payment.application.PaymentReconciliationService;
import com.ssafy.kkugi.domain.payment.application.PaymentRecoveryService;
import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 결제 테스트의 공통 준비(ADR-0038). 결제사만 {@link FakeTossServer}이고, 게이트웨이, 트랜잭션, 이벤트 발행 기록, 이용권 지급은 운영 코드
 * 그대로다. 이벤트는 비동기로 전달되므로 지급을 볼 때는 {@link #passes}가 실행기가 빌 때까지 기다린다.
 */
@SpringBootTest(
        properties = {
            "kkugi.payment.mode=TOSS",
            "kkugi.payment.toss.client-key=test_ck_unit",
            "kkugi.payment.toss.secret-key=test_sk_unit",
            "kkugi.payment.toss.security-key=" + PaymentFixtures.SECURITY_KEY,
            "kkugi.payment.toss.confirm-read-timeout=700ms"
        })
@Import(PaymentTestConfig.class)
public abstract class PaymentFixtures {
    public static final String SECURITY_KEY = "unit-test-security-key";
    protected static final long A = 38_001L;
    protected static final long B = 38_002L;
    protected static final long PRICE = PaymentProduct.AI_ROUTINE_5.getAmount();

    protected static final FakeTossServer TOSS = new FakeTossServer();

    @Autowired protected PaymentOrderService orders;
    @Autowired protected PaymentConfirmService confirms;
    @Autowired protected PaymentRecoveryService recovery;
    @Autowired protected PaymentReconciliationService reconciliation;
    @Autowired protected MovablePaymentClock clock;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected ThreadPoolTaskExecutor eventExecutor;

    @DynamicPropertySource
    static void toss(DynamicPropertyRegistry registry) {
        registry.add("kkugi.payment.toss.base-url", TOSS::baseUrl);
    }

    @BeforeEach
    @AfterEach
    protected void clearPayments() {
        EventExecutorIdle.waitFor(eventExecutor);
        TOSS.reset();
        TOSS.stall(1_500);
        clock.reset();
        jdbc.update("delete from payment_reconciliation_issue");
        jdbc.update("delete from payment_ledger_entry");
        jdbc.update("delete from payment_order");
        jdbc.update("delete from ai_routine_pass_entry");
        jdbc.update("delete from ai_routine_pass");
    }

    protected PaymentOrderView order(long member) {
        return orders.create(member, UUID.randomUUID(), PaymentProduct.AI_ROUTINE_5);
    }

    /** 정해진 시간 뒤로 옮기고 복구를 한 번 돌린다. */
    protected void recoverAfter(Duration wait) {
        clock.advance(wait);
        recovery.recoverDue();
    }

    protected String orderStatus(String orderNo) {
        return jdbc.queryForObject(
                "select status from payment_order where order_no = ?", String.class, orderNo);
    }

    protected int ledgerRows() {
        return jdbc.queryForObject("select count(*) from payment_ledger_entry", Integer.class);
    }

    /** 회원의 이용권 잔액. */
    protected int passes(long member) {
        EventExecutorIdle.waitFor(eventExecutor);
        return jdbc.queryForObject(
                "select coalesce(sum(balance), 0) from ai_routine_pass where member_id = ?",
                Integer.class,
                member);
    }
}
