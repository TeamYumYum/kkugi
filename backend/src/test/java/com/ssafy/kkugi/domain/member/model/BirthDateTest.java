package com.ssafy.kkugi.domain.member.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// 플랜 T12~T14. 생년월일 규칙은 값 객체가 지킨다(ADR-0016, Q-MEMBER-12, REQ-NF-06).
class BirthDateTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);

    // T12
    @Test
    void acceptsFourteenthBirthdayAndRejectsDayAfter() {
        assertThat(BirthDate.of(LocalDate.of(2012, 10, 19), TODAY).getValue())
                .isEqualTo(LocalDate.of(2012, 10, 19));
        assertRejected(LocalDate.of(2012, 10, 20), TODAY, ErrorCode.MEMBER_UNDER_MIN_AGE);
    }

    // T13
    @Test
    void rejectsFutureDate() {
        assertRejected(LocalDate.of(2026, 10, 20), TODAY, ErrorCode.MEMBER_BIRTH_DATE_IN_FUTURE);
        assertRejected(LocalDate.of(2027, 1, 1), TODAY, ErrorCode.MEMBER_BIRTH_DATE_IN_FUTURE);
    }

    // T14. 2월 29일생은 평년 3월 1일에 만 나이가 오른다
    @Test
    void leapDayBirthTurnsFourteenOnMarchFirst() {
        LocalDate leapDay = LocalDate.of(2012, 2, 29);

        assertRejected(leapDay, LocalDate.of(2026, 2, 28), ErrorCode.MEMBER_UNDER_MIN_AGE);
        assertThat(BirthDate.of(leapDay, LocalDate.of(2026, 3, 1)).getValue()).isEqualTo(leapDay);
    }

    // 1900-01-01이 하한이다
    @Test
    void rejectsBefore1900() {
        assertThat(BirthDate.of(LocalDate.of(1900, 1, 1), TODAY).getValue())
                .isEqualTo(LocalDate.of(1900, 1, 1));
        assertRejected(LocalDate.of(1899, 12, 31), TODAY, ErrorCode.INVALID_INPUT);
        assertRejected(LocalDate.of(0, 1, 1), TODAY, ErrorCode.INVALID_INPUT);
        assertRejected(LocalDate.MIN, TODAY, ErrorCode.INVALID_INPUT);
    }

    @Test
    void rejectsNull() {
        assertRejected(null, TODAY, ErrorCode.INVALID_INPUT);
        assertRejected(LocalDate.of(1995, 5, 5), null, ErrorCode.INVALID_INPUT);
    }

    private static void assertRejected(LocalDate value, LocalDate today, ErrorCode expected) {
        assertThatThrownBy(() -> BirthDate.of(value, today))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(expected);
    }
}
