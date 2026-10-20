package com.ssafy.kkugi.domain.member.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/**
 * 한국 시간 기준 지금과 오늘(REQ-NF-06). 온보딩 시각과 만 14세 판정의 기준일에 쓴다. 공통 {@code Clock} 빈은 인증 전용이라 쓰지 않는다. 테스트는 이
 * 부품을 대역으로 바꿔 시각을 고정한다.
 */
@Component
public class MemberClock {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final Clock clock;

    public MemberClock() {
        this(Clock.systemUTC());
    }

    MemberClock(Clock clock) {
        this.clock = clock.withZone(SEOUL);
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }
}
