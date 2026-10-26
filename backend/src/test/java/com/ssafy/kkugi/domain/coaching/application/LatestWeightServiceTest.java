package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

// S15P31E101-230 플랜 T3~T4. 현재 몸무게는 가장 최근 체중 기록이고, 기록이 없을 때만 프로필의 시작 체중으로 대신한다.
class LatestWeightServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 22);

    private final WeightRecordRepository repository = mock(WeightRecordRepository.class);
    private final MemberProfileQueryService profiles = mock(MemberProfileQueryService.class);
    private final LatestWeightService service = new LatestWeightService(repository, profiles);

    @Test
    void latestIsMostRecentRecord() {
        givenProfileWeight("70.0");
        given(repository.findFirstByMemberIdOrderByRecordedOnDesc(1L))
                .willReturn(
                        Optional.of(
                                WeightRecord.record(
                                        1L, DAY, WeightKg.of(new BigDecimal("64.5")), DAY)));

        LatestWeight latest = service.latest(1L).orElseThrow();

        assertThat(latest.weightKg()).isEqualByComparingTo("64.5");
        assertThat(latest.recordedOn()).isEqualTo(DAY);
    }

    @Test
    void fallsBackToStartWeightWithoutRecords() {
        givenProfileWeight("70.0");
        given(repository.findFirstByMemberIdOrderByRecordedOnDesc(1L)).willReturn(Optional.empty());

        LatestWeight latest = service.latest(1L).orElseThrow();

        assertThat(latest.weightKg()).isEqualByComparingTo("70.0");
        assertThat(latest.recordedOn()).isNull();
    }

    @Test
    void emptyBeforeOnboarding() {
        given(profiles.findProfile(1L)).willReturn(Optional.empty());

        assertThat(service.latest(1L)).isEmpty();
    }

    private void givenProfileWeight(String kg) {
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
