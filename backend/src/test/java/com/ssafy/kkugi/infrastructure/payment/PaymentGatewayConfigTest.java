package com.ssafy.kkugi.infrastructure.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Provider;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 실제 돈이 움직이거나 공짜 이용권이 나가는 설정이면 서버가 뜨지 않아야 한다(ADR-0038). */
class PaymentGatewayConfigTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(PaymentGatewayConfig.class);

    @Test
    void 기본은_결제를_받지_않는다() {
        runner.run(
                context ->
                        assertThat(context.getBean(PaymentGateway.class).provider())
                                .isEqualTo(Provider.OFF));
    }

    @Test
    void 운영_키로는_뜨지_않고_키를_오류에_남기지_않는다() {
        runner.withPropertyValues(
                        "kkugi.payment.mode=TOSS",
                        "kkugi.payment.toss.client-key=test_ck_x",
                        "kkugi.payment.toss.secret-key=live_sk_do-not-print")
                .run(
                        context -> {
                            assertThat(context).hasFailed();
                            assertThat(context.getStartupFailure())
                                    .rootCause()
                                    .isInstanceOf(IllegalStateException.class)
                                    .hasMessageNotContaining("live_sk");
                        });
    }

    @Test
    void 가짜_결제사는_local_프로필에서만_뜬다() {
        ApplicationContextRunner fake = runner.withPropertyValues("kkugi.payment.mode=FAKE");

        fake.run(context -> assertThat(context).hasFailed());
        fake.withPropertyValues("spring.profiles.active=local")
                .run(
                        context ->
                                assertThat(context.getBean(PaymentGateway.class).provider())
                                        .isEqualTo(Provider.FAKE));
    }
}
