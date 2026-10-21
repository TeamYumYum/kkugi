package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class MealClockTest {

    // 플랜 S15P31E101-151 T23. 서버가 UTC로 돌아도 "오늘"이 하루 밀리지 않는다
    @Test
    void 서버_시계가_UTC여도_한국_시각으로_읽는다() {
        Clock utc = Clock.fixed(Instant.parse("2026-10-19T15:30:00Z"), ZoneOffset.UTC);

        assertThat(new MealClock(utc).now()).isEqualTo(LocalDateTime.of(2026, 10, 20, 0, 30));
    }
}
