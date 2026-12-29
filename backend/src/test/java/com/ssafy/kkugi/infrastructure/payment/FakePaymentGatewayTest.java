package com.ssafy.kkugi.infrastructure.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmCommand;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmResult;
import org.junit.jupiter.api.Test;

/** 로컬 개발에서 결제 성공과 실패 화면을 모두 볼 수 있어야 한다. */
class FakePaymentGatewayTest {
    private final FakePaymentGateway gateway = new FakePaymentGateway();

    @Test
    void 결제_키가_fail로_끝날_때만_거절한다() {
        assertThat(confirm("fake-key-fail")).isInstanceOf(ConfirmResult.Rejected.class);
        assertThat(confirm("fail-key")).isInstanceOf(ConfirmResult.Approved.class);
    }

    private ConfirmResult confirm(String paymentKey) {
        return gateway.confirm(new ConfirmCommand(paymentKey, "KK-1", 3_900, "confirm-KK-1"));
    }
}
