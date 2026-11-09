package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

// 플랜 T12. 한국 시간 자정과 서버 시작 1분 뒤에 판정이 돌고, 작업 전체가 실패해도 서버 시작을 막지 않는다.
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

    // S15P31E101-579 T1~T4. 시작 실행은 시작 리스너가 아니라 1분 뒤 한 번 도는 작업이다(readiness를 막지 않는다). 잠금 이름은 그대로다
    @Test
    void startupRunIsOneTimeScheduledTaskNotReadyListener() throws Exception {
        Method onStartup = DailyGoalJudgmentScheduler.class.getMethod("onStartup");
        Scheduled scheduled = onStartup.getAnnotation(Scheduled.class);

        assertThat(scheduled).isNotNull();
        assertThat(scheduled.initialDelayString())
                .isEqualTo("${kkugi.coaching.startup-delay-minutes:1}");
        assertThat(scheduled.initialDelay()).isEqualTo(-1);
        assertThat(scheduled.timeUnit()).isEqualTo(TimeUnit.MINUTES);
        assertThat(scheduled.cron()).isEmpty();
        assertThat(scheduled.fixedDelay()).isEqualTo(-1);
        assertThat(scheduled.fixedRate()).isEqualTo(-1);
        assertThat(onStartup.getAnnotation(EventListener.class)).isNull();
        assertThat(onStartup.getAnnotation(SchedulerLock.class).name())
                .isEqualTo("coaching.daily-goal-judgment.startup");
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
