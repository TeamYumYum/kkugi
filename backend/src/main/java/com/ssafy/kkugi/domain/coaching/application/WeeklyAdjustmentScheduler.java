package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 주간 목표 재조정을 언제 돌리는가(구현 기준 1장). 매주 월요일 한국 시간 0시 10분에 돌고, 서버가 시작될 때도 한 번 돈다. 그 시각에 서버가 꺼져 있었던 주를 채우기
 * 위해서다. 이미 처리한 회원은 건너뛰므로 여러 번 돌아도 결과가 같다.
 *
 * <p>0시 10분은 하루 목표 판정(자정)과 주간 운동 판정(00:01) 뒤, 주간 리포트(0시 30분) 앞이다. 그래서 리포트는 새 목표를 읽는다.
 *
 * <p>서버 시작 실행은 {@code ApplicationReadyEvent} 리스너가 아니라 한 번 도는 {@code @Scheduled}다. 시작 리스너는 main
 * 스레드에서 돌고, 모두 끝나야 readiness가 준비되어 health가 UP이 된다. 회원마다 계산 서버를 부르는 이 배치가 그 자리에 있으면 배포의 health
 * 확인(200초)을 넘긴다(S15P31E101-545). 1분은 컨텍스트가 준비된 때부터 잰다. 그래서 다른 시작 리스너와 겹쳐 돌 수 있지만 스케줄러 스레드라
 * readiness를 막지 않는다. 스케줄러 스레드는 하나이므로 이 배치가 도는 동안 매분 도는 다른 정기 작업은 그 회차를 건너뛴다.
 *
 * <p>계산 서버가 실패한 회원은 기록이 없어 다시 시도할 수 있다. 그래서 월요일에는 매시 10분에 다시 돈다(리뷰 U3). 또 계산이 연달아 실패하면 그 실행을 멈춘다(리뷰
 * U4). 계산 서버가 응답하지 않을 때 회원마다 타임아웃을 기다리며 같은 스케줄러 스레드를 쓰는 리포트·추천 작업을 밀지 않기 위해서다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "kkugi.coaching.weekly-adjust.batch-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class WeeklyAdjustmentScheduler {

    /** 정기 실행의 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "coaching.weekly-adjustment";

    /** 서버 시작 실행의 잠금 이름. 정기 실행과 나눈다(S15P31E101-509 리뷰 U1). */
    static final String STARTUP_LOCK = LOCK + ".startup";

    /** 컨텍스트 준비 뒤 시작 실행까지의 분. 지연만 주면 Spring이 한 번만 돌린다(S15P31E101-545). */
    static final long STARTUP_DELAY_MINUTES = 1;

    /** 월요일 매시 10분. 첫 실행이 0시 10분이고 나머지는 실패한 회원의 재시도다. */
    static final String CRON = "0 10 * * * MON";

    /** 계산이 이만큼 연달아 실패하면 이번 실행을 멈춘다. 남은 회원은 다음 실행이 처리한다. */
    static final int MAX_CONSECUTIVE_FAILURES = 3;

    static final String ZONE = "Asia/Seoul";

    private final CoachingPlanRepository plans;
    private final PlanAdjustmentService service;
    private final CoachingToday today;
    private final MeterRegistry registry;

    /** 실행 ID의 MDC 키(S15P31E101-593). */
    static final String RUN_ID = "adjust_run_id";

    /** 회원별 결과 수. 태그 {@code result}는 {@link WeeklyAdjustResult} 여섯 값뿐이다(카디널리티 제한). */
    static final String RESULT_METRIC = "coaching.weekly_adjust.results";

    @SchedulerLock(name = LOCK)
    @Scheduled(cron = CRON, zone = ZONE)
    public void weekly() {
        run();
    }

    @SchedulerLock(name = STARTUP_LOCK)
    @Scheduled(initialDelay = STARTUP_DELAY_MINUTES, timeUnit = TimeUnit.MINUTES)
    public void onStartup() {
        run();
    }

    void run() {
        Map<WeeklyAdjustResult, Integer> counts = new EnumMap<>(WeeklyAdjustResult.class);
        // 실행 ID로 한 번의 실행 로그(회원별 실패 포함)를 묶는다. JSON 로그에 최상위 필드로 나온다(구현 기준 T14, S15P31E101-593)
        MDC.put(RUN_ID, UUID.randomUUID().toString().substring(0, 8));
        try {
            runEach(counts);
        } finally {
            MDC.remove(RUN_ID);
        }
    }

    private void runEach(Map<WeeklyAdjustResult, Integer> counts) {
        int consecutiveFailures = 0;
        try {
            // 이번 주 기록이 없는 회원만 고른다. 이미 처리한 주에는 바로 끝난다(S15P31E101-586)
            for (long memberId : plans.findMemberIdsToAdjust(today.weekStart())) {
                WeeklyAdjustResult result = adjustOne(memberId);
                counts.merge(result, 1, Integer::sum);
                registry.counter(RESULT_METRIC, "result", result.name()).increment();
                consecutiveFailures =
                        result == WeeklyAdjustResult.FAILED ? consecutiveFailures + 1 : 0;
                if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                    log.warn("주간 목표 재조정 계산이 연달아 실패해 이번 실행을 멈춘다. 다음 실행 때 이어서 한다.");
                    break;
                }
            }
        } catch (RuntimeException e) {
            // 회원별 실패는 adjustOne이 잡는다. 여기까지 온 것은 대상 조회 같은 전체 실패이고, 서버 시작을 막지 않는다
            log.error("주간 목표 재조정 배치가 실패했다. 다음 실행 때 다시 시도한다.", e);
        }
        // 결과별 수만 남긴다. 체중·섭취 같은 건강 정보는 로그에 남기지 않는다
        log.info("주간 목표 재조정 배치를 마쳤다. 결과={}", counts);
    }

    /** 한 회원. 실패하면 로그만 남기고 다음 회원으로 넘어간다. 계산 실패의 사유는 서비스가 남긴다. 기록이 없으므로 다음 실행 때 다시 시도한다. */
    private WeeklyAdjustResult adjustOne(long memberId) {
        try {
            return service.adjustWeekly(memberId);
        } catch (RuntimeException e) {
            log.error("주간 목표 재조정에 실패했다. 다음 실행 때 다시 시도한다. memberId={}", memberId, e);
            return WeeklyAdjustResult.FAILED;
        }
    }
}
