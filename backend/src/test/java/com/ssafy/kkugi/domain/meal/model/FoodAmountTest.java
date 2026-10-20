package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.Test;

class FoodAmountTest {

    // T1
    @Test
    void 범위_안의_정수만_만들어진다() {
        assertThat(new FoodAmount(0).grams()).isEqualTo(0);
        assertThat(new FoodAmount(5000).grams()).isEqualTo(5000);
        for (int invalid : new int[] {-1, 5001}) {
            assertThatThrownBy(() -> new FoodAmount(invalid))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.INVALID_INPUT);
        }
    }
}
