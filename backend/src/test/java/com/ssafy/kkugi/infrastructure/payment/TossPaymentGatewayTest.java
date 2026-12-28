package com.ssafy.kkugi.infrastructure.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.payment.FakeTossServer;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmCommand;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmResult;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 서버가 만드는 인증 헤더를 확인한다. 대역은 정해진 헤더가 아니면 401로 답한다(ADR-0038). */
class TossPaymentGatewayTest {

    @Test
    void 시크릿_키_원문을_받아_콜론을_붙이고_인코딩해_보낸다() {
        assertThat(confirmWith("test_sk_unit")).isInstanceOf(ConfirmResult.Approved.class);
    }

    @Test
    void 키가_틀리면_결제_실패로_단정하지_않는다() {
        assertThat(confirmWith("test_sk_wrong")).isInstanceOf(ConfirmResult.Unknown.class);
    }

    private static ConfirmResult confirmWith(String secretKey) {
        try (FakeTossServer toss = new FakeTossServer()) {
            String paymentKey = toss.authorize("KK-1", 3_900);
            ConfirmResult[] result = new ConfirmResult[1];
            new ApplicationContextRunner()
                    .withUserConfiguration(PaymentGatewayConfig.class)
                    .withPropertyValues(
                            "kkugi.payment.mode=TOSS",
                            "kkugi.payment.toss.base-url=" + toss.baseUrl(),
                            "kkugi.payment.toss.client-key=test_ck_unit",
                            "kkugi.payment.toss.secret-key=" + secretKey)
                    .run(
                            context ->
                                    result[0] =
                                            context.getBean(PaymentGateway.class)
                                                    .confirm(
                                                            new ConfirmCommand(
                                                                    paymentKey,
                                                                    "KK-1",
                                                                    3_900,
                                                                    "confirm-KK-1")));
            return result[0];
        }
    }
}
