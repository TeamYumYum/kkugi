package com.ssafy.kkugi.domain.growth.application;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/** 지급 시각은 한국 시간이며 DB DATETIME(6)의 정밀도로 고정한다. 인증용 공통 시계는 사용하지 않는다. */
@Component
public class GrowthAwardTime {
    private final Clock clock;

    public GrowthAwardTime() {
        this(Clock.systemUTC());
    }

    GrowthAwardTime(Clock clock) {
        this.clock = clock.withZone(ZoneId.of("Asia/Seoul"));
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
