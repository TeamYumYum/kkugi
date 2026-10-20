package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

// 리뷰 C1. 서버 시간대가 UTC여도 "오늘"은 한국 시간으로 읽는다(REQ-NF-06, 플랜 S15P31E101-143 설계 결정 5).
class GrowthTodayTest {

    @Test
    void UTC로는_전날이어도_한국_시간_날짜를_돌려준다() {
        // 2026-10-18T15:30Z는 한국 시간 10/19(월) 0시 30분이다
        Clock utc = Clock.fixed(Instant.parse("2026-10-18T15:30:00Z"), ZoneOffset.UTC);

        assertThat(new GrowthToday(utc).get()).isEqualTo(LocalDate.of(2026, 10, 19));
    }

    @Test
    void 한국_시간_자정_직전은_그날이다() {
        // 2026-10-19T14:59:59Z는 한국 시간 10/19(월) 23시 59분 59초다
        Clock utc = Clock.fixed(Instant.parse("2026-10-19T14:59:59Z"), ZoneOffset.UTC);

        assertThat(new GrowthToday(utc).get()).isEqualTo(LocalDate.of(2026, 10, 19));
    }
}
