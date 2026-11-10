package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.OneTimeTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

// 플랜 S15P31E101-498, 리뷰 U3·U4·U8. 회원별 실패 격리, 연속 실패 때 멈춤, 월요일 매시 재시도
// 플랜 S15P31E101-545 T1·T2·T2b. 서버 시작 실행은 시작 리스너가 아니라 1분 뒤 한 번 도는 작업이다(readiness를 막지 않는다)
class WeeklyAdjustmentSchedulerTest {

    private final CoachingPlanRepository plans = mock(CoachingPlanRepository.class);
    private final PlanAdjustmentService service = mock(PlanAdjustmentService.class);
    private final CoachingToday today = mock(CoachingToday.class);
    private final io.micrometer.core.instrument.simple.SimpleMeterRegistry registry =
            new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
    private final WeeklyAdjustmentScheduler scheduler =
            new WeeklyAdjustmentScheduler(plans, service, today, registry);

    // S15P31E101-593 T1. 한 번의 실행 로그를 실행 ID로 묶는다. 실행 중에는 MDC에 같은 ID가 있고 끝나면 지운다
    @Test
    void runIdIsInMdcDuringRunAndClearedAfter() {
        openPlans(1L, 2L);
        java.util.List<String> seen = new java.util.ArrayList<>();
        when(service.adjustWeekly(anyLong()))
                .thenAnswer(
                        call -> {
                            seen.add(org.slf4j.MDC.get(WeeklyAdjustmentScheduler.RUN_ID));
                            return WeeklyAdjustResult.ADJUSTED;
                        });

        scheduler.run();

        assertThat(seen).hasSize(2).doesNotContainNull();
        assertThat(seen.get(0)).isEqualTo(seen.get(1));
        assertThat(org.slf4j.MDC.get(WeeklyAdjustmentScheduler.RUN_ID)).isNull();
    }

    // S15P31E101-593 T2. 회원별 결과를 결과 태그로 센다
    @Test
    void countsResults() {
        openPlans(1L, 2L, 3L);
        when(service.adjustWeekly(1L)).thenReturn(WeeklyAdjustResult.ADJUSTED);
        when(service.adjustWeekly(2L)).thenReturn(WeeklyAdjustResult.HELD);
        when(service.adjustWeekly(3L)).thenThrow(new IllegalStateException("boom"));

        scheduler.run();

        assertThat(count("ADJUSTED")).isEqualTo(1.0);
        assertThat(count("HELD")).isEqualTo(1.0);
        assertThat(count("FAILED")).isEqualTo(1.0);
    }

    private double count(String result) {
        return registry.counter(WeeklyAdjustmentScheduler.RESULT_METRIC, "result", result).count();
    }

    // S15P31E101-586 T3. 이번 주를 모두 처리했으면 서비스를 부르지 않고 끝난다
    @Test
    void nothingToAdjustFinishesWithoutCalls() {
        openPlans();

        scheduler.run();

        verify(service, times(0)).adjustWeekly(anyLong());
    }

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

    // T1
    @Test
    void startupRunIsOneTimeScheduledTaskNotReadyListener() throws Exception {
        Method onStartup = WeeklyAdjustmentScheduler.class.getMethod("onStartup");
        Scheduled scheduled = onStartup.getAnnotation(Scheduled.class);

        assertThat(scheduled).isNotNull();
        assertThat(scheduled.initialDelay()).isEqualTo(1);
        assertThat(scheduled.timeUnit()).isEqualTo(TimeUnit.MINUTES);
        assertThat(scheduled.cron()).isEmpty();
        assertThat(scheduled.fixedDelay()).isEqualTo(-1);
        assertThat(scheduled.fixedRate()).isEqualTo(-1);
        assertThat(onStartup.getAnnotation(EventListener.class)).isNull();
    }

    // T2
    @Test
    void startupRunKeepsStartupLock() throws Exception {
        SchedulerLock lock =
                WeeklyAdjustmentScheduler.class
                        .getMethod("onStartup")
                        .getAnnotation(SchedulerLock.class);

        assertThat(lock.name()).isEqualTo("coaching.weekly-adjustment.startup");
    }

    // T2b. 테스트 설정은 batch-enabled=false라 전체 컨텍스트 테스트에는 이 빈이 없다. 작은 컨텍스트로 Spring의 등록 결과를 본다
    @Test
    void springRegistersStartupRunAsOneTimeTask() {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(SchedulingOnly.class)) {
            // Spring 7은 실행 객체를 결과 추적용으로 감싼다. 작업의 문자열이 메서드 이름이다
            Map<String, Object> tasksByMethod =
                    context.getBean(ScheduledTaskHolder.class).getScheduledTasks().stream()
                            .map(ScheduledTask::getTask)
                            .collect(
                                    Collectors.toMap(
                                            task ->
                                                    task.toString()
                                                            .substring(
                                                                    task.toString().lastIndexOf('.')
                                                                            + 1),
                                            task -> task));

            assertThat(tasksByMethod.get("onStartup")).isInstanceOf(OneTimeTask.class);
            assertThat(tasksByMethod.get("weekly")).isInstanceOf(CronTask.class);
        }
        // 1분 지연이라 컨텍스트가 닫힐 때까지 돌지 않는다
        verify(PLANS, times(0)).findMemberIdsToAdjust(any());
    }

    @Configuration
    @EnableScheduling
    static class SchedulingOnly {

        @Bean
        WeeklyAdjustmentScheduler scheduler() {
            return new WeeklyAdjustmentScheduler(
                    PLANS,
                    mock(PlanAdjustmentService.class),
                    mock(CoachingToday.class),
                    new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
        }
    }

    private static final CoachingPlanRepository PLANS = mock(CoachingPlanRepository.class);

    /** 이번 주(월요일) 재조정 대상 회원. 스케줄러는 이 목록만 돈다(S15P31E101-586). */
    private void openPlans(Long... memberIds) {
        when(today.weekStart()).thenReturn(MONDAY);
        when(plans.findMemberIdsToAdjust(MONDAY)).thenReturn(List.of(memberIds));
    }

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);
}
