package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/**
 * 한국 시간 기준 지금(REQ-NF-06). 식사의 당일 규칙은 서버가 명령을 받은 시각으로 판단한다. 공통 {@code Clock} 빈은 인증 전용이라 쓰지 않는다. 테스트는
 * 이 부품을 대역으로 바꿔 시각을 고정한다.
 */
@Component
public class MealClock {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final LocalDate ACCEPTED_FROM = LocalDate.of(1000, 1, 1);
    static final LocalDate ACCEPTED_TO = LocalDate.of(9999, 12, 30);

    private final Clock clock;

    public MealClock() {
        this(Clock.systemUTC());
    }

    /** 테스트가 고정 시각을 넣는다. 어느 시간대의 시계를 받아도 한국 시간으로 읽는다. */
    MealClock(Clock clock) {
        this.clock = clock.withZone(SEOUL);
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** 오프셋이 있는 시각을 같은 순간의 한국 시간으로 바꾼다. */
    static LocalDateTime toSeoul(OffsetDateTime at) {
        if (!isAccepted(at.toLocalDate())) {
            throw outOfRange();
        }
        LocalDateTime seoul = at.atZoneSameInstant(SEOUL).toLocalDateTime();
        if (!isAccepted(seoul.toLocalDate())) {
            throw outOfRange();
        }
        return seoul;
    }

    private static boolean isAccepted(LocalDate date) {
        return !date.isBefore(ACCEPTED_FROM) && !date.isAfter(ACCEPTED_TO);
    }

    private static BusinessException outOfRange() {
        return new BusinessException(
                ErrorCode.INVALID_INPUT, "eatenAt: 1000-01-01부터 9999-12-30까지의 시각이어야 한다");
    }
}
