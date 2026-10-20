package com.ssafy.kkugi.domain.member.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 플랜 T10·T11. 프로필 몸무게 범위는 값 객체가 지킨다(ADR-0016, Q-MEMBER-12).
class MemberWeightKgTest {

    // T10
    @ParameterizedTest
    @ValueSource(strings = {"20", "65.5", "300"})
    void acceptsBoundaryValues(String raw) {
        MemberWeightKg weight = MemberWeightKg.of(new BigDecimal(raw));

        assertThat(weight.getValue()).isEqualByComparingTo(raw);
        assertThat(weight.getValue().scale()).isEqualTo(2);
    }

    // T10. 범위는 반올림 전에 비교하므로 19.995는 거절된다
    @ParameterizedTest
    @ValueSource(strings = {"19.995", "300.01"})
    void rejectsOutOfRange(String raw) {
        assertThatThrownBy(() -> MemberWeightKg.of(new BigDecimal(raw)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_WEIGHT_OUT_OF_RANGE);
    }

    // T11
    @Test
    void roundsToTwoDecimalsAfterRangeCheck() {
        assertThat(MemberWeightKg.of(new BigDecimal("65.555")).getValue())
                .isEqualByComparingTo("65.56");
    }

    // 이탈 2. 몸무게가 없으면 범위 오류다
    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> MemberWeightKg.of(null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_WEIGHT_OUT_OF_RANGE);
    }
}
