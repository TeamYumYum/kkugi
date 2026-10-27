package com.ssafy.kkugi.domain.coaching.application;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import org.springframework.stereotype.Component;

/**
 * 한국 시간 기준 오늘(REQ-NF-06). 계획 시작일과 하루 목표의 미래 판단에 쓴다. 공통 {@code Clock} 빈은 인증용(UTC)이라 쓰지 않는다. 테스트는 이
 * 부품을 대역으로 바꾸거나 고정 시계를 넣는다.
 */
@Component
public class CoachingToday {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final Clock clock;

    public CoachingToday() {
        this(Clock.systemUTC());
    }

    /** 어느 시간대의 시계를 받아도 날짜는 한국 시간으로 읽는다. */
    CoachingToday(Clock clock) {
        this.clock = clock.withZone(SEOUL);
    }

    public LocalDate get() {
        return LocalDate.now(clock);
    }

    /** 한국 시간 오늘이 속한 주의 월요일. 한 주는 월요일 00:00부터다(REQ-NF-06). */
    public LocalDate weekStart() {
        return get().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** 지금 한국 시각(+09:00). 폰이 "언제 기준인지"를 보여 줄 때 쓴다(REQ-HOME-06). */
    public OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}
