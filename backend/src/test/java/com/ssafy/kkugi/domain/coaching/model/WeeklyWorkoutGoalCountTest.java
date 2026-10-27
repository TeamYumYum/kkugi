package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

// 플랜 S15P31E101-258 T1(W01). 1과 7은 되고, 0·8·빈 값은 안 된다. 소수는 요청을 읽을 때 거절된다(T11).
class WeeklyWorkoutGoalCountTest {

    @Test
    void acceptsOneToSeven() {
        assertThat(WeeklyWorkoutGoalCount.of(1).getValue()).isEqualTo(1);
        assertThat(WeeklyWorkoutGoalCount.of(7).getValue()).isEqualTo(7);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, 8, -1})
    void rejectsOutOfRange(Integer value) {
        assertThatThrownBy(() -> WeeklyWorkoutGoalCount.of(value))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE);
    }
}
