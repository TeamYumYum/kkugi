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

// 플랜 S15P31E101-259 T19. 매주 월요일 한국 시간 00:01과 서버 시작 때 주 마감이 돌고, 작업 전체가 실패해도 서버 시작을 막지 않는다(D6).
class WeeklyWorkoutJudgmentSchedulerTest {

    @Test
    void cronIsSeoulMonday() throws Exception {
        Scheduled scheduled =
                WeeklyWorkoutJudgmentScheduler.class
                        .getMethod("atWeekClose")
                        .getAnnotation(Scheduled.class);
        EventListener listener =
                WeeklyWorkoutJudgmentScheduler.class
                        .getMethod("onStartup")
                        .getAnnotation(EventListener.class);

        assertThat(scheduled.cron()).isEqualTo("0 1 0 * * *");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
        assertThat(listener.value()).containsExactly(ApplicationReadyEvent.class);
    }

    @Test
    void failureDoesNotEscape() {
        WeeklyWorkoutJudgmentService service = mock(WeeklyWorkoutJudgmentService.class);
        willThrow(new IllegalStateException("db down")).given(service).closeUnjudgedWeeks();
        WeeklyWorkoutJudgmentScheduler scheduler = new WeeklyWorkoutJudgmentScheduler(service);

        assertThatCode(scheduler::onStartup).doesNotThrowAnyException();
        assertThatCode(scheduler::atWeekClose).doesNotThrowAnyException();
        verify(service, times(2)).closeUnjudgedWeeks();
    }
}
