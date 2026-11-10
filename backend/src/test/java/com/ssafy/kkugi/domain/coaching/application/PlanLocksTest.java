package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.dao.PessimisticLockingFailureException;

class PlanLocksTest {

    // S15P31E101-593 리뷰 R2 F3. 잠금이 시간 초과로 실패해도 시도 시간을 남기고 예외는 그대로 전파한다
    @Test
    void lockFailureIsTimedAndRethrown() {
        DailyGoalRepository goals = mock(DailyGoalRepository.class);
        CoachingPlanRepository plans = mock(CoachingPlanRepository.class);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        when(plans.findOpenForUpdate(anyLong()))
                .thenThrow(new PessimisticLockingFailureException("timeout"));
        when(goals.findForUpdate(anyLong(), any())).thenReturn(java.util.Optional.empty());

        PlanLocks locks = new PlanLocks(goals, plans, registry);

        assertThatThrownBy(() -> locks.lock(1L, LocalDate.of(2026, 11, 16), PlanLocks.Path.MANUAL))
                .isInstanceOf(PessimisticLockingFailureException.class);
        assertThat(registry.get(PlanLocks.METRIC).tag("path", "manual").timer().count())
                .isEqualTo(1);
    }
}
