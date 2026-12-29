package com.ssafy.kkugi.infrastructure.payment;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway;
import com.ssafy.kkugi.domain.payment.application.PaymentWebhookVerifier;
import com.ssafy.kkugi.global.properties.PaymentProperties;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * 결제사 구현을 고른다(ADR-0038). 잘못된 설정은 결제를 받기 전에 기동 실패로 드러낸다.
 *
 * <ul>
 *   <li>{@code FAKE}는 돈을 받지 않고 이용권을 주므로 local 프로필이 아니면 기동하지 않는다.
 *   <li>{@code TOSS}는 시크릿 키가 {@code test_}로 시작하지 않으면 기동하지 않는다. 실제 돈이 움직이지 않게 하려는 것이다.
 * </ul>
 */
@Configuration
@EnableConfigurationProperties(PaymentProperties.class)
public class PaymentGatewayConfig {
    static final String TEST_KEY_PREFIX = "test_";

    @Bean
    PaymentGateway paymentGateway(PaymentProperties properties, Environment environment) {
        return switch (properties.mode()) {
            case OFF -> new DisabledPaymentGateway();
            case FAKE -> {
                if (!environment.acceptsProfiles(Profiles.of("local"))) {
                    throw new IllegalStateException("가짜 결제사는 local 프로필에서만 쓴다");
                }
                yield new FakePaymentGateway();
            }
            case TOSS -> {
                // 키 값을 예외 메시지에 넣지 않는다
                if (!properties.toss().secretKey().startsWith(TEST_KEY_PREFIX)
                        || !properties.toss().clientKey().startsWith(TEST_KEY_PREFIX)) {
                    throw new IllegalStateException(
                            "토스페이먼츠 키는 테스트 키(test_)만 쓴다. TOSS_PAYMENTS_SECRET_KEY와"
                                    + " TOSS_PAYMENTS_CLIENT_KEY를 확인한다");
                }
                yield new TossPaymentGateway(properties.toss());
            }
        };
    }

    @Bean
    PaymentWebhookVerifier paymentWebhookVerifier(PaymentProperties properties) {
        return new TossWebhookVerifier(properties.toss().securityKey(), Clock.systemUTC());
    }
}
