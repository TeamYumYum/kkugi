package com.ssafy.kkugi.domain.payment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.payment.FakeTossServer.Fault;
import com.ssafy.kkugi.domain.payment.PaymentFixtures;
import com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus;
import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import com.ssafy.kkugi.global.config.SchedulingConfig;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Duration;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** 결제 플랜 T1~T7. 주문, 승인, 결과를 모르는 승인의 복구를 본다. 상태는 응답이 아니라 DB와 결제사 기록으로 확인한다. */
class PaymentFlowTest extends PaymentFixtures {

    @Autowired PaymentSettlementService settlement;
    @Autowired ApplicationContext context;
    @MockitoSpyBean MemberOnboardingStatus members;

    @Test
    void 같은_등록_키로_두_번_주문하면_주문은_하나다() {
        UUID key = UUID.randomUUID();

        PaymentOrderView first = orders.create(A, key, PaymentProduct.AI_ROUTINE_5);
        PaymentOrderView second = orders.create(A, key, PaymentProduct.AI_ROUTINE_5);

        assertThat(second.orderNo()).isEqualTo(first.orderNo());
        assertThat(first.amount()).isEqualTo(PRICE);
        assertThat(jdbc.queryForObject("select count(*) from payment_order", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void 금액이_주문과_다르면_결제사를_부르지_않는다() {
        PaymentOrderView order = order(A);
        String key = TOSS.authorize(order.orderNo(), 100);

        assertError(
                () -> confirms.confirm(A, order.orderNo(), key, 100),
                ErrorCode.PAYMENT_AMOUNT_MISMATCH);

        assertThat(TOSS.confirmRequests()).isZero();
        assertThat(orderStatus(order.orderNo())).isEqualTo("READY");
    }

    @Test
    void 다른_회원의_주문은_없는_주문이다() {
        PaymentOrderView order = order(A);
        String key = TOSS.authorize(order.orderNo(), PRICE);

        assertError(
                () -> confirms.confirm(B, order.orderNo(), key, PRICE),
                ErrorCode.PAYMENT_ORDER_NOT_FOUND);
        assertError(() -> orders.get(B, order.orderNo()), ErrorCode.PAYMENT_ORDER_NOT_FOUND);

        assertThat(TOSS.confirmRequests()).isZero();
        assertThat(orderStatus(order.orderNo())).isEqualTo("READY");
    }

    @Test
    void 승인되면_원장에_한_줄을_적고_이용권을_한_번_준다() {
        PaymentOrderView order = order(A);
        String key = TOSS.authorize(order.orderNo(), PRICE);

        PaymentOrderView paid = confirms.confirm(A, order.orderNo(), key, PRICE);
        PaymentOrderView again = confirms.confirm(A, order.orderNo(), key, PRICE);

        assertThat(paid.status()).isEqualTo(PaymentOrderStatus.PAID);
        assertThat(paid.approvedAt()).isNotNull();
        assertThat(again).isEqualTo(paid);
        assertThat(TOSS.confirmRequests()).isEqualTo(1);
        assertThat(ledgerRows()).isEqualTo(1);
        assertThat(passes(A)).isEqualTo(5);
    }

    @Test
    void 결제된_주문에_다른_결제_키를_보내면_거절한다() {
        PaymentOrderView order = order(A);
        confirms.confirm(A, order.orderNo(), TOSS.authorize(order.orderNo(), PRICE), PRICE);
        String other = TOSS.authorize(order.orderNo(), PRICE);

        assertError(
                () -> confirms.confirm(A, order.orderNo(), other, PRICE),
                ErrorCode.PAYMENT_ORDER_CONFLICT);

        assertThat(TOSS.approvals()).hasSize(1);
    }

    @Test
    void 다른_주문이_쓴_결제_키는_거절한다() {
        PaymentOrderView first = order(A);
        String key = TOSS.authorize(first.orderNo(), PRICE);
        confirms.confirm(A, first.orderNo(), key, PRICE);
        PaymentOrderView second = order(A);

        assertError(
                () -> confirms.confirm(A, second.orderNo(), key, PRICE),
                ErrorCode.PAYMENT_ORDER_CONFLICT);

        assertThat(orderStatus(second.orderNo())).isEqualTo("READY");
        assertThat(passes(A)).isEqualTo(5);
    }

    @Test
    void 승인_전에_탈퇴한_회원의_결제는_새로_승인하지_않는다() {
        TOSS.faults(orderNo -> Fault.DROP);
        PaymentOrderView order = order(A);
        confirms.confirm(A, order.orderNo(), TOSS.authorize(order.orderNo(), PRICE), PRICE);
        TOSS.faults(orderNo -> Fault.NONE);
        given(members.isWithdrawn(A)).willReturn(true);

        recoverAfter(Duration.ofMinutes(1));
        assertThat(orderStatus(order.orderNo())).isEqualTo("UNKNOWN");
        recoverAfter(Duration.ofMinutes(40));

        assertThat(orderStatus(order.orderNo())).isEqualTo("FAILED");
        assertThat(TOSS.approvals()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "ABORTED, FAILED",
        "EXPIRED, FAILED",
        "CANCELED, FAILED",
        "PARTIAL_CANCELED, UNKNOWN",
        "WAITING_FOR_DEPOSIT, UNKNOWN"
    })
    void 복구는_돈이_남지_않은_상태만_실패로_닫는다(String providerStatus, String expected) {
        TOSS.faults(orderNo -> Fault.DROP);
        PaymentOrderView order = order(A);
        String key = TOSS.authorize(order.orderNo(), PRICE);
        confirms.confirm(A, order.orderNo(), key, PRICE);
        TOSS.state(key, providerStatus);

        recoverAfter(Duration.ofMinutes(1));

        assertThat(orderStatus(order.orderNo())).isEqualTo(expected);
        assertThat(ledgerRows()).isZero();
    }

    @Test
    void 확인_중인_결제가_있는_회원에게만_알린다() {
        TOSS.faults(orderNo -> Fault.APPROVE_THEN_DROP);
        PaymentOrderView order = order(A);
        assertThat(orders.catalog(A).checkingPayment()).isFalse();
        confirms.confirm(A, order.orderNo(), TOSS.authorize(order.orderNo(), PRICE), PRICE);

        assertThat(orders.catalog(A).checkingPayment()).isTrue();
        assertThat(orders.catalog(B).checkingPayment()).isFalse();
        recoverAfter(Duration.ofMinutes(1));
        assertThat(orders.catalog(A).checkingPayment()).isFalse();
    }

    @Test
    void 결제_작업은_따로_돌고_다른_작업은_기본_스케줄러에_남는다() {
        assertThat(context.containsBean("taskScheduler")).isTrue();
        assertThat(context.getBean(SchedulingConfig.PAYMENT_SCHEDULER))
                .isNotSameAs(context.getBean("taskScheduler"));
    }

    @Test
    void 카드사가_거절하면_실패로_끝나고_이용권이_없다() {
        TOSS.faults(orderNo -> Fault.REJECT);
        PaymentOrderView order = order(A);

        PaymentOrderView failed =
                confirms.confirm(A, order.orderNo(), TOSS.authorize(order.orderNo(), PRICE), PRICE);

        assertThat(failed.status()).isEqualTo(PaymentOrderStatus.FAILED);
        assertThat(failed.failureCode()).isEqualTo("REJECT_CARD_COMPANY");
        assertThat(ledgerRows()).isZero();
        assertThat(passes(A)).isZero();
    }

    @ParameterizedTest
    @EnumSource(names = {"APPROVE_THEN_DROP", "APPROVE_THEN_STALL", "APPROVE_THEN_500"})
    void 승인됐는데_답을_못_받으면_실패로_보지_않고_복구가_확정한다(Fault fault) {
        TOSS.faults(orderNo -> fault);
        PaymentOrderView order = order(A);

        PaymentOrderView unknown =
                confirms.confirm(A, order.orderNo(), TOSS.authorize(order.orderNo(), PRICE), PRICE);

        assertThat(unknown.status()).isEqualTo(PaymentOrderStatus.UNKNOWN);
        assertThat(unknown.failureCode()).isNull();
        assertThat(TOSS.approvals()).containsExactly(order.orderNo());

        recoverAfter(Duration.ofSeconds(6));

        assertThat(orderStatus(order.orderNo())).isEqualTo("PAID");
        assertThat(TOSS.approvals()).hasSize(1);
        assertThat(ledgerRows()).isEqualTo(1);
        assertThat(passes(A)).isEqualTo(5);
    }

    @ParameterizedTest
    @EnumSource(names = {"DROP", "ERROR_500"})
    void 승인_전에_끊기면_같은_멱등키로_다시_승인해_한_번만_받는다(Fault fault) {
        TOSS.faults(orderNo -> fault);
        PaymentOrderView order = order(A);
        confirms.confirm(A, order.orderNo(), TOSS.authorize(order.orderNo(), PRICE), PRICE);
        assertThat(orderStatus(order.orderNo())).isEqualTo("UNKNOWN");
        assertThat(TOSS.approvals()).isEmpty();

        TOSS.faults(orderNo -> Fault.NONE);
        recoverAfter(Duration.ofSeconds(6));

        assertThat(orderStatus(order.orderNo())).isEqualTo("PAID");
        assertThat(TOSS.approvals()).hasSize(1);
        assertThat(passes(A)).isEqualTo(5);
    }

    @Test
    void 결제사_조회가_안_되는_동안은_모르는_채로_둔다() {
        TOSS.faults(orderNo -> Fault.APPROVE_THEN_DROP);
        PaymentOrderView order = order(A);
        confirms.confirm(A, order.orderNo(), TOSS.authorize(order.orderNo(), PRICE), PRICE);
        TOSS.lookupDown(true);

        // 승인 가능 시간과 결제 유효 시간이 모두 지나도 조회로 확인하지 못했으면 닫지 않는다
        recoverAfter(Duration.ofHours(1));
        assertThat(orderStatus(order.orderNo())).isEqualTo("UNKNOWN");

        TOSS.lookupDown(false);
        recoverAfter(Duration.ofMinutes(11));
        assertThat(orderStatus(order.orderNo())).isEqualTo("PAID");
        assertThat(passes(A)).isEqualTo(5);
    }

    @Test
    void 승인_가능_시간이_지나면_다시_승인하지_않고_유효_시간_뒤에_실패로_닫는다() {
        TOSS.faults(orderNo -> Fault.DROP);
        PaymentOrderView order = order(A);
        confirms.confirm(A, order.orderNo(), TOSS.authorize(order.orderNo(), PRICE), PRICE);
        int requests = TOSS.confirmRequests();

        recoverAfter(Duration.ofMinutes(11));
        assertThat(orderStatus(order.orderNo())).isEqualTo("UNKNOWN");
        assertThat(TOSS.confirmRequests()).isEqualTo(requests);

        recoverAfter(Duration.ofMinutes(25));
        assertThat(orderStatus(order.orderNo())).isEqualTo("FAILED");
        assertThat(TOSS.approvals()).isEmpty();
        assertThat(passes(A)).isZero();
    }

    @Test
    void 승인_의도만_남기고_서버가_죽은_주문도_복구한다() {
        // 승인을 부르기 직전에 멈춘 상태를 만든다. 진행 중으로 보는 시간이 지나야 복구가 집는다
        PaymentOrderView order = order(A);
        String key = TOSS.authorize(order.orderNo(), PRICE);
        settlement.beginConfirm(A, order.orderNo(), key, PRICE);

        recoverAfter(Duration.ofSeconds(30));
        assertThat(orderStatus(order.orderNo())).isEqualTo("CONFIRMING");

        recoverAfter(Duration.ofSeconds(31));
        assertThat(orderStatus(order.orderNo())).isEqualTo("PAID");
        assertThat(TOSS.approvals()).hasSize(1);
        assertThat(passes(A)).isEqualTo(5);
    }

    @Test
    void 확인_간격은_두_배씩_늘다가_10분에서_멈춘다() {
        assertThat(PaymentSettlementService.checkInterval(0)).isEqualTo(Duration.ofSeconds(5));
        assertThat(PaymentSettlementService.checkInterval(3)).isEqualTo(Duration.ofSeconds(40));
        assertThat(PaymentSettlementService.checkInterval(1_000)).isEqualTo(Duration.ofMinutes(10));
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
