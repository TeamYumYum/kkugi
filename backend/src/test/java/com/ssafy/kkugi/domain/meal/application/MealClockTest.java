package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MealClockTest {

    // 플랜 S15P31E101-151 T23. 서버가 UTC로 돌아도 "오늘"이 하루 밀리지 않는다
    @Test
    void 서버_시계가_UTC여도_한국_시각으로_읽는다() {
        Clock utc = Clock.fixed(Instant.parse("2026-10-19T15:30:00Z"), ZoneOffset.UTC);

        assertThat(new MealClock(utc).now()).isEqualTo(LocalDateTime.of(2026, 10, 20, 0, 30));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "+999999999-12-31T23:59:59Z",
                "-999999999-01-01T00:00:00+18:00",
                "0999-12-31T23:59:59+09:00",
                "9999-12-31T00:00:00+09:00",
                "9999-12-30T20:00:00-05:00"
            })
    void 받을_수_있는_날짜_밖의_시각은_형식_오류다(String at) {
        assertThatThrownBy(() -> MealClock.toSeoul(OffsetDateTime.parse(at)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void 받을_수_있는_범위의_끝_시각은_한국_시간으로_바꾼다() {
        assertThat(MealClock.toSeoul(OffsetDateTime.parse("1000-01-01T00:00:00Z")).toLocalDate())
                .isEqualTo(LocalDate.of(1000, 1, 1));
        assertThat(MealClock.toSeoul(OffsetDateTime.parse("9999-12-30T14:59:59Z")))
                .isEqualTo(LocalDateTime.of(9999, 12, 30, 23, 59, 59));
    }
}
