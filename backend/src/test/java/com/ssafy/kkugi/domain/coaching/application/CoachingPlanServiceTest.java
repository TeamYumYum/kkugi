package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

// 리뷰 R1 F4·R2 F2. 같은 회원의 계획을 동시에 만들어 열린 계획 유일 제약에 걸리면 먼저 커밋된 계획을 다시 읽어 쓴다.
// H2 테스트 스키마에는 이 유일 제약(생성 열)이 없어 통합 테스트로는 이 경로를 지나지 못한다.
class CoachingPlanServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 20);

    private final CoachingPlanWriter writer = mock(CoachingPlanWriter.class);
    private final CoachingPlanRepository repository = mock(CoachingPlanRepository.class);
    private final MemberProfileQueryService profiles = mock(MemberProfileQueryService.class);
    private final WeightRecordRepository weightRecords = mock(WeightRecordRepository.class);

    private final CoachingPlanService service =
            new CoachingPlanService(
                    writer,
                    repository,
                    profiles,
                    new PlanInputSource(profiles, new LatestWeightService(weightRecords, profiles)),
                    mock(PlanAdjustmentService.class),
                    mock(DailyGoalWriter.class),
                    new CoachingToday(
                            Clock.fixed(Instant.parse("2026-10-20T03:00:00Z"), ZoneOffset.UTC)));

    @Test
    void rereadsPlanOnUniqueViolation() {
        CoachingPlan committed =
                CoachingPlan.byFormula(
                        1L,
                        new PlanInput(
                                Gender.FEMALE,
                                LocalDate.of(1996, 3, 1),
                                new BigDecimal("160"),
                                new BigDecimal("60"),
                                HealthGoal.LOSE,
                                ActivityLevel.MODERATE),
                        new TargetCalculator(),
                        DAY);
        given(repository.findByMemberIdAndEndedOnIsNull(1L))
                .willReturn(Optional.empty())
                .willReturn(Optional.of(committed));
        given(profiles.findProfile(1L))
                .willReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160.0"),
                                        new BigDecimal("60.0"),
                                        "LOSE",
                                        "MODERATE")));
        given(writer.createIfAbsent(anyLong(), any(), any(), any()))
                .willThrow(new DataIntegrityViolationException("uk_program_open_member_id"));

        Optional<CoachingPlan> result = service.ensurePlan(1L);

        assertThat(result).containsSame(committed);
        verify(repository, times(2)).findByMemberIdAndEndedOnIsNull(1L);
    }

    // S15P31E101-230 플랜 T13. 새 계획의 몸무게는 프로필의 시작 체중이 아니라 가장 최근 체중 기록이다
    @Test
    void newPlanUsesLatestWeightRecord() {
        givenNoPlanAndProfileWeight("70.0");
        given(weightRecords.findFirstByMemberIdOrderByRecordedOnDesc(1L))
                .willReturn(
                        Optional.of(
                                WeightRecord.record(
                                        1L, DAY, WeightKg.of(new BigDecimal("64.5")), DAY)));

        service.ensurePlan(1L);

        assertThat(capturedInput().weightKg()).isEqualByComparingTo("64.5");
    }

    // S15P31E101-230 플랜 T14. 체중 기록이 없으면 시작 체중으로 계산한다
    @Test
    void newPlanUsesStartWeightWithoutRecords() {
        givenNoPlanAndProfileWeight("70.0");
        given(weightRecords.findFirstByMemberIdOrderByRecordedOnDesc(1L))
                .willReturn(Optional.empty());

        service.ensurePlan(1L);

        assertThat(capturedInput().weightKg()).isEqualByComparingTo("70.0");
    }

    private void givenNoPlanAndProfileWeight(String kg) {
        given(repository.findByMemberIdAndEndedOnIsNull(1L)).willReturn(Optional.empty());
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

    private PlanInput capturedInput() {
        ArgumentCaptor<PlanInput> input = ArgumentCaptor.forClass(PlanInput.class);
        verify(writer).createIfAbsent(anyLong(), any(), input.capture(), any());
        return input.getValue();
    }
}
