package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RecordRewardReconcileSchedulerTest {

    private final RecordRewardReconciler reconciler = mock(RecordRewardReconciler.class);
    private final RecordRewardReconcileScheduler scheduler =
            new RecordRewardReconcileScheduler(
                    reconciler,
                    new GrowthAwardTime(
                            Clock.fixed(Instant.parse("2026-12-28T03:17:00Z"), ZoneOffset.UTC)));

    @Test
    void 한_시간_전까지의_두_시간을_대사한다() {
        scheduler.hourly();

        verify(reconciler)
                .reconcile(
                        LocalDateTime.of(2026, 12, 28, 9, 17),
                        LocalDateTime.of(2026, 12, 28, 11, 17));
    }

    @Test
    void 대사가_실패해도_예외를_던지지_않는다() {
        when(reconciler.reconcile(any(), any())).thenThrow(new IllegalStateException("DB 중단"));

        assertThatCode(scheduler::hourly).doesNotThrowAnyException();
    }
}
