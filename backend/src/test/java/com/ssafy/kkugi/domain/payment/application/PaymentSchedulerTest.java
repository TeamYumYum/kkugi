package com.ssafy.kkugi.domain.payment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Provider;
import com.ssafy.kkugi.global.config.SchedulingConfig;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.scheduling.annotation.Scheduled;

/** 기본 빌드의 다른 테스트는 정기 실행을 끄고 서비스를 직접 부른다. 그래서 정기 실행이 서비스를 부르는지는 여기서만 본다(ADR-0038). */
class PaymentSchedulerTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 29, 5, 10);

    private final PaymentRecoveryService recovery = mock();
    private final PaymentReconciliationService reconciliation = mock();
    private final PaymentGateway gateway = mock();
    private final PaymentClock clock = mock();
    private final PaymentSettlementService settlement = mock();
    private final PaymentScheduler scheduler =
            new PaymentScheduler(recovery, reconciliation, gateway, clock, settlement);

    @BeforeEach
    void fixClock() {
        given(clock.now()).willReturn(NOW);
        given(gateway.provider()).willReturn(Provider.TOSS);
    }

    @Test
    void 결제를_켠_서버는_복구를_돌린다() {
        scheduler.recover();

        verify(recovery).recoverDue();
    }

    @Test
    void 결제를_켠_서버는_방금_끝난_거래를_빼고_대사한다() {
        scheduler.reconcileRecent();
        scheduler.reconcileDaily();

        LocalDateTime to = NOW.minusMinutes(2);
        verify(reconciliation).reconcile(to.minusHours(2), to);
        verify(reconciliation).reconcile(to.minusDays(3), to);
    }

    @Test
    void 결제를_끈_서버는_복구와_대사를_돌리지_않는다() {
        given(gateway.provider()).willReturn(Provider.OFF);

        scheduler.recover();
        scheduler.reconcileRecent();
        scheduler.reconcileDaily();

        verifyNoInteractions(recovery, reconciliation);
    }

    @Test
    void 결제를_끈_서버만_시작할_때_남은_주문을_센다() {
        scheduler.warnUnresolvedWhenOff();
        verifyNoInteractions(settlement);

        given(gateway.provider()).willReturn(Provider.OFF);
        scheduler.warnUnresolvedWhenOff();
        verify(settlement).countUnresolved();
    }

    @ParameterizedTest
    @ValueSource(strings = {"recover", "reconcileRecent", "reconcileDaily"})
    void 결제_작업은_다른_정기_작업과_다른_스레드에서_돈다(String method) throws Exception {
        Scheduled scheduled =
                PaymentScheduler.class.getMethod(method).getAnnotation(Scheduled.class);

        assertThat(scheduled.scheduler()).isEqualTo(SchedulingConfig.PAYMENT_SCHEDULER);
    }

    @Test
    void 한_회차가_실패해도_예외를_던지지_않는다() {
        willThrow(new IllegalStateException("복구 실패")).given(recovery).recoverDue();
        given(reconciliation.reconcile(any(), any())).willThrow(new IllegalStateException("대사 실패"));

        assertThatCode(scheduler::recover).doesNotThrowAnyException();
        assertThatCode(scheduler::reconcileRecent).doesNotThrowAnyException();
    }
}
