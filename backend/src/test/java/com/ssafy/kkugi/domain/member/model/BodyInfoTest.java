package com.ssafy.kkugi.domain.member.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// 플랜 T15. 신체 정보는 다섯 값을 한 번에 비교한다(Q-MEMBER-08).
class BodyInfoTest {

    static final LocalDate TODAY = LocalDate.of(2026, 10, 19);

    // T15
    @Test
    void equalOnlyWhenAllFiveValuesEqual() {
        assertThat(body("175.5", "70")).isEqualTo(body("175.50", "70.00"));
        assertThat(body("175.5", "70")).hasSameHashCodeAs(body("175.50", "70.00"));
        assertThat(body("175.5", "70")).isNotEqualTo(body("176", "70"));
    }

    @Test
    void rejectsMissingValue() {
        assertThatThrownBy(
                        () ->
                                BodyInfo.of(
                                        Gender.MALE,
                                        BirthDate.of(LocalDate.of(1995, 5, 5), TODAY),
                                        HeightCm.of(new BigDecimal("175")),
                                        MemberWeightKg.of(new BigDecimal("70")),
                                        null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    /** 남성, 1995-05-05생, 보통 활동량에서 키와 몸무게만 정한 신체 정보. */
    static BodyInfo body(String heightCm, String weightKg) {
        return BodyInfo.of(
                Gender.MALE,
                BirthDate.of(LocalDate.of(1995, 5, 5), TODAY),
                HeightCm.of(new BigDecimal(heightCm)),
                MemberWeightKg.of(new BigDecimal(weightKg)),
                ActivityLevel.MODERATE);
    }
}
