package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-497 T9
class EstimateStateTest {

    @Test
    void rejectsNonPositive() {
        assertThatThrownBy(() -> new EstimateState(0, 90_000))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new EstimateState(2000, -1)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new EstimateState(Double.NaN, 90_000))
                .isInstanceOf(BusinessException.class);
    }
}
