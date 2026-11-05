package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

// 리뷰 U11. 주간 재조정의 주 시작일은 실행한 요일과 관계없이 그 주 월요일(한국 시간)이다
class CoachingTodayWeekStartTest {

    @Test
    void tuesdayAndSundayBelongToThatMonday() {
        assertThat(on("2026-11-10T03:00:00Z").weekStart()).isEqualTo(LocalDate.of(2026, 11, 9));
        assertThat(on("2026-11-15T14:00:00Z").weekStart()).isEqualTo(LocalDate.of(2026, 11, 9));
    }

    @Test
    void mondayJustAfterMidnightInSeoulIsThatMonday() {
        // 일요일 15:10 UTC = 월요일 0:10 한국 시간
        assertThat(on("2026-11-08T15:10:00Z").weekStart()).isEqualTo(LocalDate.of(2026, 11, 9));
    }

    private static CoachingToday on(String instant) {
        return new CoachingToday(Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }
}
