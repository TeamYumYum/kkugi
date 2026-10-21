package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

// 플랜 T13~T14. 같은 날짜 동시 생성은 다시 읽어 기존 하루 목표를 쓰고, 오늘은 한국 시간으로 정한다(REQ-NF-06).
class DailyGoalServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 20);

    private final DailyGoalWriter writer = mock(DailyGoalWriter.class);
    private final DailyGoalRepository repository = mock(DailyGoalRepository.class);
    private final CoachingPlanService planService = mock(CoachingPlanService.class);

    private final CoachingPlan plan =
            CoachingPlan.byFormula(
                    1L,
                    new PlanInput(
                            Gender.MALE,
                            LocalDate.of(1998, 3, 2),
                            new BigDecimal("175"),
                            new BigDecimal("70"),
                            HealthGoal.MAINTAIN,
                            ActivityLevel.LIGHT),
                    new TargetCalculator(),
                    DAY);

    private DailyGoalService serviceAt(String instant) {
        return new DailyGoalService(
                writer,
                repository,
                planService,
                new CoachingToday(Clock.fixed(Instant.parse(instant), java.time.ZoneOffset.UTC)));
    }

    @Test
    void retriesOnUniqueViolation() {
        DailyGoal existing = DailyGoal.of(plan, DAY, DAY);
        given(planService.ensurePlan(1L)).willReturn(Optional.of(plan));
        given(repository.findByMemberIdAndGoalDate(1L, DAY))
                .willReturn(Optional.empty())
                .willReturn(Optional.of(existing));
        given(writer.createIfAbsent(any(), eq(DAY), any()))
                .willThrow(
                        new DataIntegrityViolationException("uk_daily_goal_member_id_goal_date"));

        DailyGoal result = serviceAt("2026-10-20T03:00:00Z").get(1L, DAY);

        assertThat(result).isSameAs(existing);
        verify(repository, times(2)).findByMemberIdAndGoalDate(anyLong(), eq(DAY));
    }

    @Test
    void todayUsesSeoulTime() {
        // UTC 10/19 15:30은 한국 10/20 00:30이다. 서버 시계가 UTC여도 10/20을 미래로 거절하지 않는다
        given(planService.ensurePlan(1L)).willReturn(Optional.of(plan));
        given(repository.findByMemberIdAndGoalDate(1L, DAY)).willReturn(Optional.empty());
        given(writer.createIfAbsent(plan, DAY, DAY)).willReturn(DailyGoal.of(plan, DAY, DAY));

        DailyGoal result = serviceAt("2026-10-19T15:30:00Z").get(1L, DAY);

        assertThat(result.getGoalDate()).isEqualTo(DAY);
    }
}
