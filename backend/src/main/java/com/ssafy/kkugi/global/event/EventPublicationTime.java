package com.ssafy.kkugi.global.event;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/**
 * 발행 기록의 시각을 정하는 시계다(S15P31E101-792 플랜 D10). 기록을 쓰는 쪽, 처리됨을 표시하는 쪽, 릴레이가 모두 이 시계를 써서 같은 기준으로 비교한다.
 *
 * <p>시각은 한국 시간이며 DB {@code DATETIME(6)}의 정밀도로 자른다. 다른 칸과 같은 기준이어야 사람이 SQL로 줄을 볼 때 헷갈리지 않는다. 전역
 * {@code Clock} 빈을 두지 않는 기존 관례대로, 테스트는 package-private 생성자로 고정 시계를 넘긴다.
 */
@Component
class EventPublicationTime {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final Clock clock;

    EventPublicationTime() {
        this(Clock.systemUTC());
    }

    EventPublicationTime(Clock clock) {
        this.clock = clock.withZone(SEOUL);
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
