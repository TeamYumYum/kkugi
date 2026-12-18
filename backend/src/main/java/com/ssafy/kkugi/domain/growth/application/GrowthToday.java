package com.ssafy.kkugi.domain.growth.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/**
 * 한국 시간 기준 오늘(REQ-NF-06). 성장 조회의 "이번 주"와 뱃지 소급 확인({@link BadgeAwarder#eligible})의 끝 날짜를 정할 때 쓴다. 공통
 * {@code Clock} 빈은 인증 전용이라 쓰지 않고, 새 공통 빈도 만들지 않는다(플랜 S15P31E101-143 설계 결정 5). 테스트는 이 부품을 대역으로 바꿔
 * 날짜를 고정한다.
 */
@Component
public class GrowthToday {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final Clock clock;

    public GrowthToday() {
        this(Clock.systemUTC());
    }

    /** 테스트가 고정 시각을 넣는다. 어느 시간대의 시계를 받아도 날짜는 한국 시간으로 읽는다. */
    GrowthToday(Clock clock) {
        this.clock = clock.withZone(SEOUL);
    }

    public LocalDate get() {
        return LocalDate.now(clock);
    }
}
