package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.Test;

class MealIfMatchTest {

    @Test
    void 정수와_따옴표_ETag를_버전으로_읽는다() {
        assertThat(MealIfMatch.parse("0")).isZero();
        assertThat(MealIfMatch.parse("3")).isEqualTo(3L);
        assertThat(MealIfMatch.parse("\"12\"")).isEqualTo(12L);
        assertThat(MealIfMatch.parse("W/\"7\"")).isEqualTo(7L);
        assertThat(MealIfMatch.parse("  \"4\"  ")).isEqualTo(4L);
    }

    @Test
    void 없거나_형식이_틀리면_INVALID_INPUT이다() {
        assertThatThrownBy(() -> MealIfMatch.parse(null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> MealIfMatch.parse("   "))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> MealIfMatch.parse("*"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> MealIfMatch.parse("W/\"abc\""))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }
}
