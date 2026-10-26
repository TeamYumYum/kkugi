package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

// S15P31E101-230 플랜 T17. 시작 체중은 한국 시간 오늘로 쓰고, 회원의 같은 날 기록과 겹쳐 유일 키에 걸리면 예외 없이 건너뛴다.
class StartWeightServiceTest {

    private final WeightRecordWriter writer = mock(WeightRecordWriter.class);
    private final MemberProfileQueryService profiles = mock(MemberProfileQueryService.class);

    // UTC 10/25 15:30은 한국 10/26 00:30이다
    private final StartWeightService service =
            new StartWeightService(
                    writer,
                    profiles,
                    new CoachingToday(
                            Clock.fixed(Instant.parse("2026-10-25T15:30:00Z"), ZoneOffset.UTC)));

    @Test
    void recordsStartWeightOnSeoulToday() {
        givenStartWeight("70.0");
        given(writer.recordStartIfAbsent(anyLong(), any(), any())).willReturn(true);

        assertThat(service.recordStartWeight(1L)).isTrue();
        verify(writer)
                .recordStartIfAbsent(
                        eq(1L),
                        eq(WeightKg.of(new BigDecimal("70.0"))),
                        eq(LocalDate.of(2026, 10, 26)));
    }

    @Test
    void skipsOnUniqueViolation() {
        givenStartWeight("70.0");
        given(writer.recordStartIfAbsent(anyLong(), any(), any()))
                .willThrow(
                        new DataIntegrityViolationException(
                                "uk_weight_record_member_id_recorded_on"));

        assertThat(service.recordStartWeight(1L)).isFalse();
    }

    @Test
    void doesNothingBeforeOnboarding() {
        given(profiles.findProfile(1L)).willReturn(Optional.empty());

        assertThat(service.recordStartWeight(1L)).isFalse();
        verify(writer, never()).recordStartIfAbsent(anyLong(), any(), any());
    }

    private void givenStartWeight(String kg) {
        given(profiles.findProfile(1L))
                .willReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160.0"),
                                        new BigDecimal(kg),
                                        "LOSE",
                                        "MODERATE")));
    }
}
