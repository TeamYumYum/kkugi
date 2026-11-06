package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-499 T8·T9 보강(리뷰). 직접 수정 범위의 경계와 성별 하한
class ManualRangeTest {

    @Test
    void eightyToHundredTwentyPercentInclusive() {
        assertThat(ManualRange.of(new BigDecimal("1600.0"), Gender.FEMALE))
                .isEqualTo(new ManualRange(1280, 1920));
    }

    @Test
    void maleFloorIsFifteenHundred() {
        assertThat(ManualRange.of(new BigDecimal("1400.0"), Gender.MALE))
                .isEqualTo(new ManualRange(1500, 1680));
    }

    @Test
    void floorAboveUpperLeavesFloorOnly() {
        // 성별이 바뀐 뒤 목표를 유지해 추천값이 낮게 남았다. 그래도 하한 하나는 고를 수 있다
        assertThat(ManualRange.of(new BigDecimal("1240.0"), Gender.MALE))
                .isEqualTo(new ManualRange(1500, 1500));
    }
}
