package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.config.OneTimeTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

// 리뷰 V1·V2와 플랜 T13·T16. 서버 시작 때 하루 목표 판정 → 주간 운동 마감 → 리포트 생성 → 도착 알림 순서로 부르고,
// 생성은 월요일 00:30, 알림은 09:00이 지났을 때만 부른다.
class WeeklyReportStartupTest {

    private final DailyGoalJudgmentService dailyGoals = mock(DailyGoalJudgmentService.class);
    private final WeeklyWorkoutJudgmentService weeklyWorkouts =
            mock(WeeklyWorkoutJudgmentService.class);
    private final WeeklyReportService reports = mock(WeeklyReportService.class);
    private final WeeklyReportNotificationService notifications =
            mock(WeeklyReportNotificationService.class);

    // 한국 시간 = UTC + 9. 2026-11-16은 월요일이다
    private WeeklyReportStartup startupAt(String utc) {
        return startupWith(new CoachingToday(Clock.fixed(Instant.parse(utc), ZoneOffset.UTC)));
    }

    private WeeklyReportStartup startupWith(CoachingToday today) {
        return new WeeklyReportStartup(dailyGoals, weeklyWorkouts, reports, notifications, today);
    }

    // S15P31E101-579 T1~T4. 시작 실행은 시작 리스너가 아니라 1분 뒤 한 번 도는 작업이다(readiness를 막지 않는다). 잠금 이름은 그대로다
    @Test
    void startupRunIsOneTimeScheduledTaskNotReadyListener() throws Exception {
        Method onStartup = WeeklyReportStartup.class.getMethod("onStartup");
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
                .isEqualTo("coaching.weekly-report-startup");
    }

    // V1·V2
    @Test
    void 판정_마감_생성_알림_순서로_부른다() {
        // 월요일 10:00
        startupAt("2026-11-16T01:00:00Z").onStartup();

        InOrder order = inOrder(dailyGoals, weeklyWorkouts, reports, notifications);
        order.verify(dailyGoals).judgeUnjudgedDays();
        order.verify(weeklyWorkouts).closeUnjudgedWeeks();
        order.verify(reports).createLastWeek();
        order.verify(notifications).notifyLastWeek();
    }

    // T13
    @Test
    void 월요일_00시30분_전이면_판정만_하고_만들지_않는다() {
        // 월요일 00:10
        startupAt("2026-11-15T15:10:00Z").onStartup();

        verify(dailyGoals).judgeUnjudgedDays();
        verify(weeklyWorkouts).closeUnjudgedWeeks();
        verify(reports, never()).createLastWeek();
        verify(notifications, never()).notifyLastWeek();
    }

    // T16
    @Test
    void 월요일_09시_전이면_만들기만_하고_알림은_보내지_않는다() {
        // 월요일 08:50
        startupAt("2026-11-15T23:50:00Z").onStartup();

        verify(reports).createLastWeek();
        verify(notifications, never()).notifyLastWeek();
    }

    @Test
    void 한_단계가_실패해도_다음_단계로_간다() {
        willThrow(new IllegalStateException("db down")).given(weeklyWorkouts).closeUnjudgedWeeks();
        willThrow(new IllegalStateException("ai down")).given(reports).createLastWeek();

        assertThatCode(() -> startupAt("2026-11-16T01:00:00Z").onStartup())
                .doesNotThrowAnyException();

        verify(notifications).notifyLastWeek();
    }

    // 다른 테스트가 시계 부품을 목으로 바꿔도 서버 시작이 실패하지 않는다
    @Test
    void 시계를_읽지_못해도_서버_시작을_막지_않는다() {
        assertThatCode(() -> startupWith(mock(CoachingToday.class)).onStartup())
                .doesNotThrowAnyException();

        verify(dailyGoals).judgeUnjudgedDays();
        verify(reports, never()).createLastWeek();
        verify(notifications, never()).notifyLastWeek();
    }

    // S15P31E101-579 T5. Spring이 시작 실행을 한 번 도는 작업으로 등록한다. 1분 지연이라 컨텍스트가 닫힐 때까지 돌지 않는다
    @Test
    void springRegistersStartupRunAsOneTimeTask() {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(SchedulingOnly.class)) {
            // Spring 7은 실행 객체를 결과 추적용으로 감싼다. 작업의 문자열이 메서드 이름이다
            Object task =
                    context.getBean(ScheduledTaskHolder.class).getScheduledTasks().stream()
                            .map(ScheduledTask::getTask)
                            .filter(each -> each.toString().endsWith(".onStartup"))
                            .collect(Collectors.toList())
                            .get(0);

            assertThat(task).isInstanceOf(OneTimeTask.class);
        }
        verify(SchedulingOnly.DAILY_GOALS, never()).judgeUnjudgedDays();
    }

    @Configuration
    @EnableScheduling
    static class SchedulingOnly {

        static final DailyGoalJudgmentService DAILY_GOALS = mock(DailyGoalJudgmentService.class);

        @Bean
        WeeklyReportStartup startup() {
            return new WeeklyReportStartup(
                    DAILY_GOALS,
                    mock(WeeklyWorkoutJudgmentService.class),
                    mock(WeeklyReportService.class),
                    mock(WeeklyReportNotificationService.class),
                    new CoachingToday(
                            Clock.fixed(Instant.parse("2026-11-16T01:00:00Z"), ZoneOffset.UTC)));
        }
    }
}
