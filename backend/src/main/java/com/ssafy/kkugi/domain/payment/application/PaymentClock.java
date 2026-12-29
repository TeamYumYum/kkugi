package com.ssafy.kkugi.domain.payment.application;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/** Payment의 시계. DB에 넣는 시각은 모두 이 한국 시간이다. 테스트는 대역으로 시간을 넘긴다. */
@Component
public class PaymentClock {
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private final Clock clock = Clock.system(ZONE);

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
