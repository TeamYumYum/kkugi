package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

// 플랜 T12. 한국 시간 자정과 서버 시작 때 판정이 돌고, 작업 전체가 실패해도 서버 시작을 막지 않는다.
class DailyGoalJudgmentSchedulerTest {

    @Test
    void cronIsSeoulMidnight() throws Exception {
        Scheduled scheduled =
                DailyGoalJudgmentScheduler.class
                        .getMethod("atMidnight")
                        .getAnnotation(Scheduled.class);

        assertThat(scheduled.cron()).isEqualTo("0 0 0 * * *");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
    }

    @Test
    void runsOnStartup() throws Exception {
        EventListener listener =
                DailyGoalJudgmentScheduler.class
                        .getMethod("onStartup")
                        .getAnnotation(EventListener.class);

        assertThat(listener.value()).containsExactly(ApplicationReadyEvent.class);
    }

    @Test
    void failureDoesNotEscape() {
        DailyGoalJudgmentService service = mock(DailyGoalJudgmentService.class);
        willThrow(new IllegalStateException("db down")).given(service).judgeUnjudgedDays();
        DailyGoalJudgmentScheduler scheduler = new DailyGoalJudgmentScheduler(service);

        assertThatCode(scheduler::onStartup).doesNotThrowAnyException();
        assertThatCode(scheduler::atMidnight).doesNotThrowAnyException();
        verify(service, times(2)).judgeUnjudgedDays();
    }
}
