package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 플랜 T1~T3. 체중 범위는 값 객체가 지킨다(ADR-0016, Q-COACH-15).
class WeightKgTest {

    @ParameterizedTest
    @ValueSource(strings = {"20", "20.00", "65.5", "300", "300.00"})
    void acceptsBoundaryValues(String raw) {
        WeightKg weight = WeightKg.of(new BigDecimal(raw));

        assertThat(weight.getValue()).isEqualByComparingTo(raw);
        assertThat(weight.getValue().scale()).isEqualTo(2);
    }

    @Test
    void roundsToTwoDecimalsAfterRangeCheck() {
        assertThat(WeightKg.of(new BigDecimal("65.555")).getValue()).isEqualByComparingTo("65.56");
        assertThat(WeightKg.of(new BigDecimal("299.999")).getValue())
                .isEqualByComparingTo("300.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"19.99", "19.995", "19.999", "0", "-1"})
    void rejectsBelowMinimum(String raw) {
        assertThatThrownBy(() -> WeightKg.of(new BigDecimal(raw)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.WEIGHT_OUT_OF_RANGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"300.01", "300.004", "999", "1E+100000000"})
    void rejectsAboveMaximum(String raw) {
        assertThatThrownBy(() -> WeightKg.of(new BigDecimal(raw)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.WEIGHT_OUT_OF_RANGE);
    }
}
