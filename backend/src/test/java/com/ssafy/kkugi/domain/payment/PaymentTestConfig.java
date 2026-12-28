package com.ssafy.kkugi.domain.payment;

import com.ssafy.kkugi.domain.payment.application.PaymentClock;
import java.time.Duration;
import java.time.LocalDateTime;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 결제 테스트가 시간을 넘길 수 있게 하는 시계. */
@TestConfiguration
public class PaymentTestConfig {

    @Bean
    @Primary
    MovablePaymentClock movablePaymentClock() {
        return new MovablePaymentClock();
    }

    public static class MovablePaymentClock extends PaymentClock {
        private volatile Duration offset = Duration.ZERO;

        @Override
        public LocalDateTime now() {
            return super.now().plus(offset);
        }

        public void advance(Duration by) {
            offset = offset.plus(by);
        }

        public void reset() {
            offset = Duration.ZERO;
        }
    }
}
