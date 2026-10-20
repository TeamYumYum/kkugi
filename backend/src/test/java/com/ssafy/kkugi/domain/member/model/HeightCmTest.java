package com.ssafy.kkugi.domain.member.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 플랜 T8·T9. 키 범위는 값 객체가 지킨다(ADR-0016, Q-MEMBER-12).
class HeightCmTest {

    // T8
    @ParameterizedTest
    @ValueSource(strings = {"100", "175.5", "250"})
    void acceptsBoundaryValues(String raw) {
        HeightCm height = HeightCm.of(new BigDecimal(raw));

        assertThat(height.getValue()).isEqualByComparingTo(raw);
        assertThat(height.getValue().scale()).isEqualTo(2);
    }

    // T8. 범위는 반올림 전에 비교한다
    @ParameterizedTest
    @ValueSource(strings = {"99.99", "99.995", "250.001"})
    void rejectsOutOfRange(String raw) {
        assertRejected(new BigDecimal(raw));
    }

    // T9
    @Test
    void roundsToTwoDecimalsAfterRangeCheck() {
        assertThat(HeightCm.of(new BigDecimal("175.555")).getValue())
                .isEqualByComparingTo("175.56");
    }

    @Test
    void rejectsNull() {
        assertRejected(null);
    }

    private static void assertRejected(BigDecimal value) {
        assertThatThrownBy(() -> HeightCm.of(value))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_HEIGHT_OUT_OF_RANGE);
    }
}
