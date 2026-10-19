package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// 플랜 T6~T7. 활동량은 필수이고(Q-MEMBER-04) 키·몸무게는 0보다 크다.
class PlanInputTest {

    private static final LocalDate BIRTH = LocalDate.of(1996, 10, 20);

    private static PlanInput input(BigDecimal heightCm, BigDecimal weightKg, ActivityLevel act) {
        return new PlanInput(Gender.FEMALE, BIRTH, heightCm, weightKg, HealthGoal.MAINTAIN, act);
    }

    @Test
    void ageIsFullYearsOnDate() {
        PlanInput input = input(new BigDecimal("160"), new BigDecimal("55"), ActivityLevel.LIGHT);

        assertThat(input.ageOn(LocalDate.of(2026, 10, 19))).isEqualTo(29);
        assertThat(input.ageOn(LocalDate.of(2026, 10, 20))).isEqualTo(30);
    }

    @Test
    void rejectsBirthDateAfterCalculationDate() {
        PlanInput input = input(new BigDecimal("160"), new BigDecimal("55"), ActivityLevel.LIGHT);

        assertInvalid(() -> input.ageOn(BIRTH.minusDays(1)));
        assertInvalid(() -> input.ageOn(BIRTH.minusYears(10)));
        assertThat(input.ageOn(BIRTH)).isZero();
    }

    @Test
    void calculatorRejectsFutureBirthDate() {
        PlanInput input = input(new BigDecimal("160"), new BigDecimal("55"), ActivityLevel.LIGHT);

        assertInvalid(() -> new TargetCalculator().calculate(input, BIRTH.minusYears(10)));
    }

    @Test
    void rejectsMissingActivityLevel() {
        assertThatThrownBy(() -> input(new BigDecimal("160"), new BigDecimal("55"), null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void rejectsNonPositiveBody() {
        assertInvalid(() -> input(BigDecimal.ZERO, new BigDecimal("55"), ActivityLevel.LIGHT));
        assertInvalid(
                () -> input(new BigDecimal("160"), new BigDecimal("-1"), ActivityLevel.LIGHT));
        assertInvalid(() -> input(null, new BigDecimal("55"), ActivityLevel.LIGHT));
    }

    @Test
    void rejectsMissingGenderBirthDateOrGoal() {
        BigDecimal h = new BigDecimal("160");
        BigDecimal w = new BigDecimal("55");
        assertInvalid(
                () -> new PlanInput(null, BIRTH, h, w, HealthGoal.MAINTAIN, ActivityLevel.LIGHT));
        assertInvalid(
                () ->
                        new PlanInput(
                                Gender.FEMALE,
                                null,
                                h,
                                w,
                                HealthGoal.MAINTAIN,
                                ActivityLevel.LIGHT));
        assertInvalid(() -> new PlanInput(Gender.FEMALE, BIRTH, h, w, null, ActivityLevel.LIGHT));
    }

    private static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }
}
