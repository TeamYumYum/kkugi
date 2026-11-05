package com.ssafy.kkugi.global.properties;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

// S15P31E101-510 리뷰: 남은 열량 상한이 1 미만이면 기동할 때 거절한다.
class LastMealPropertiesTest {

    @Test
    void rejectsNonPositiveMaxRemainingKcal() {
        assertThatThrownBy(
                        () ->
                                new LastMealProperties(
                                        LocalTime.of(17, 0), Duration.ofMinutes(10), 4, 30, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidRefreshSettings() {
        assertThatThrownBy(
                        () ->
                                new LastMealProperties(
                                        LocalTime.of(17, 0),
                                        Duration.ofMinutes(10),
                                        4,
                                        30,
                                        1000,
                                        -1,
                                        Duration.ofMinutes(2)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                        () ->
                                new LastMealProperties(
                                        LocalTime.of(17, 0),
                                        Duration.ofMinutes(10),
                                        4,
                                        30,
                                        1000,
                                        2,
                                        Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
