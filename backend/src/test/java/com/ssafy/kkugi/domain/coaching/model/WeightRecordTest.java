package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// 플랜 T4~T7. 기록 날짜와 체중 변경 규칙은 애그리거트가 지킨다(ADR-0016, Q-COACH-15).
class WeightRecordTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 16);

    private static WeightKg kg(String raw) {
        return WeightKg.of(new BigDecimal(raw));
    }

    @Test
    void recordsTodayAndPast() {
        WeightRecord today = WeightRecord.record(1L, TODAY, kg("65.5"), TODAY);
        WeightRecord yesterday = WeightRecord.record(1L, TODAY.minusDays(1), kg("65.0"), TODAY);

        assertThat(today.getMemberId()).isEqualTo(1L);
        assertThat(today.getRecordedOn()).isEqualTo(TODAY);
        assertThat(today.getWeight()).isEqualTo(kg("65.5"));
        assertThat(today.getSource()).isEqualTo(WeightSource.MANUAL);
        assertThat(yesterday.getRecordedOn()).isEqualTo(TODAY.minusDays(1));
    }

    @Test
    void rejectsFutureDate() {
        assertThatThrownBy(() -> WeightRecord.record(1L, TODAY.plusDays(1), kg("65.5"), TODAY))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.WEIGHT_DATE_IN_FUTURE);
    }

    @Test
    void rejectsDateBefore1900() {
        assertThat(WeightRecord.record(1L, LocalDate.of(1900, 1, 1), kg("65.5"), TODAY))
                .isNotNull();
        assertThatThrownBy(
                        () ->
                                WeightRecord.record(
                                        1L, LocalDate.of(1899, 12, 31), kg("65.5"), TODAY))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void changeWeightKeepsDate() {
        WeightRecord record = WeightRecord.record(1L, TODAY, kg("65.0"), TODAY);

        record.changeWeight(kg("65.8"));

        assertThat(record.getWeight()).isEqualTo(kg("65.8"));
        assertThat(record.getRecordedOn()).isEqualTo(TODAY);
        assertThat(record.getMemberId()).isEqualTo(1L);
    }

    @Test
    void changeWeightRejectsOutOfRange() {
        WeightRecord record = WeightRecord.record(1L, TODAY, kg("65.0"), TODAY);

        assertThatThrownBy(() -> record.changeWeight(kg("19.99")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.WEIGHT_OUT_OF_RANGE);
        assertThat(record.getWeight()).isEqualTo(kg("65.0"));
    }
}
