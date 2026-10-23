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

    /**
     * 받을 수 있는 식사 시각의 한국 날짜. MySQL DATETIME이 담는 범위이며, 식사 조회(S15P31E101-171)의 날짜 범위와 같다. 이 밖의 값은 시간대
     * 변환이 넘치거나 저장할 수 없어 당일 규칙을 보기 전에 형식 오류로 거절한다.
     */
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

    /**
     * 오프셋이 있는 시각을 같은 순간의 한국 시간으로 바꾼다. 받을 수 있는 날짜 밖이면 400 INVALID_INPUT이다. 변환 전에 보낸 날짜를 먼저 확인해 극단
     * 연도에서 변환이 넘치지 않게 한다.
     */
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
