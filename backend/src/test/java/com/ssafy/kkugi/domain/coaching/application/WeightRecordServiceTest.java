package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

// 플랜 T10~T11. 오늘은 한국 시간으로 정하고(REQ-NF-06), 같은 날 동시 기록의 유일 제약 위반은 한 번 다시 쓴다.
class WeightRecordServiceTest {

    private final WeightRecordWriter writer = mock(WeightRecordWriter.class);
    private final WeightRecordRepository repository = mock(WeightRecordRepository.class);

    private WeightRecordService serviceAt(String instant) {
        return new WeightRecordService(
                writer, repository, Clock.fixed(Instant.parse(instant), WeightRecordService.SEOUL));
    }

    @Test
    void todayUsesSeoulTime() {
        // UTC 10/16 15:30은 한국 10/17 00:30이다. 서버 시계가 UTC여도 한국 날짜로 오늘을 정한다
        LocalDate seoulToday = LocalDate.of(2026, 10, 17);
        WeightRecordResult saved =
                new WeightRecordResult(
                        WeightRecord.record(
                                1L, seoulToday, WeightKg.of(new BigDecimal("65.5")), seoulToday),
                        true);
        given(writer.upsert(anyLong(), any(), any(), any())).willReturn(saved);

        serviceAt("2026-10-16T15:30:00Z").record(1L, seoulToday, new BigDecimal("65.5"));

        verify(writer).upsert(eq(1L), eq(seoulToday), any(), eq(seoulToday));
    }

    @Test
    void springConstructorUsesSeoulClock() {
        // 실제 빈이 쓰는 생성자도 한국 시계여야 한다. 위 테스트는 시계를 직접 넣으므로 이것을 못 잡는다
        assertThat(new WeightRecordService(writer, repository))
                .extracting("clock")
                .extracting(clock -> ((Clock) clock).getZone())
                .isEqualTo(WeightRecordService.SEOUL);
    }

    @Test
    void retriesAsUpdateOnUniqueViolation() {
        LocalDate day = LocalDate.of(2026, 10, 17);
        WeightRecordResult updated =
                new WeightRecordResult(
                        WeightRecord.record(1L, day, WeightKg.of(new BigDecimal("65.5")), day),
                        false);
        given(writer.upsert(anyLong(), any(), any(), any()))
                .willThrow(
                        new DataIntegrityViolationException(
                                "uk_weight_record_member_id_recorded_on"))
                .willReturn(updated);

        WeightRecordResult result =
                serviceAt("2026-10-17T03:00:00Z").record(1L, day, new BigDecimal("65.5"));

        assertThat(result).isSameAs(updated);
        verify(writer, times(2)).upsert(eq(1L), eq(day), any(), eq(day));
    }
}
