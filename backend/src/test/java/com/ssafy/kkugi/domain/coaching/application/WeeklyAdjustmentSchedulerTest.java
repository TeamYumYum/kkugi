package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

// 플랜 S15P31E101-498, 리뷰 U3·U4·U8. 회원별 실패 격리, 연속 실패 때 멈춤, 월요일 매시 재시도
class WeeklyAdjustmentSchedulerTest {

    private final CoachingPlanRepository plans = mock(CoachingPlanRepository.class);
    private final PlanAdjustmentService service = mock(PlanAdjustmentService.class);
    private final WeeklyAdjustmentScheduler scheduler =
            new WeeklyAdjustmentScheduler(plans, service);

    @Test
    void cronIsEveryHourOnMondayInSeoul() throws Exception {
        Scheduled scheduled =
                WeeklyAdjustmentScheduler.class.getMethod("weekly").getAnnotation(Scheduled.class);

        assertThat(scheduled.cron()).isEqualTo("0 10 * * * MON");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
    }

    @Test
    void oneMemberFailureDoesNotStopOthers() {
        openPlans(1L, 2L, 3L);
        when(service.adjustWeekly(1L)).thenThrow(new IllegalStateException("boom"));
        when(service.adjustWeekly(2L)).thenReturn(WeeklyAdjustResult.ADJUSTED);
        when(service.adjustWeekly(3L)).thenReturn(WeeklyAdjustResult.HELD);

        scheduler.run();

        verify(service).adjustWeekly(3L);
    }

    @Test
    void stopsAfterConsecutiveCalculationFailures() {
        openPlans(1L, 2L, 3L, 4L, 5L);
        when(service.adjustWeekly(anyLong())).thenReturn(WeeklyAdjustResult.FAILED);

        scheduler.run();

        verify(service, times(WeeklyAdjustmentScheduler.MAX_CONSECUTIVE_FAILURES))
                .adjustWeekly(anyLong());
    }

    @Test
    void successResetsFailureCount() {
        openPlans(1L, 2L, 3L, 4L, 5L);
        when(service.adjustWeekly(anyLong())).thenReturn(WeeklyAdjustResult.FAILED);
        when(service.adjustWeekly(3L)).thenReturn(WeeklyAdjustResult.ADJUSTED);

        scheduler.run();

        verify(service, times(5)).adjustWeekly(anyLong());
    }

    private void openPlans(Long... memberIds) {
        List<CoachingPlan> list =
                java.util.Arrays.stream(memberIds)
                        .map(
                                id -> {
                                    CoachingPlan plan = mock(CoachingPlan.class);
                                    when(plan.getMemberId()).thenReturn(id);
                                    return plan;
                                })
                        .toList();
        when(plans.findByEndedOnIsNull()).thenReturn(list);
    }
}
