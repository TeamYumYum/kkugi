package com.ssafy.kkugi.domain.coaching.application;

import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 하루 목표 판정을 언제 돌리는가. 매일 한국 시간 자정에 돌고, 서버가 시작될 때도 한 번 돈다. 자정에 서버가 꺼져 있었던 날을 바로 채우기 위해서다. 이미 판정된 날은
 * 건너뛰므로 여러 번 돌아도 결과가 같다. 서버가 여러 대여도 작업 잠금(S15P31E101-509)이 한 대만 돌린다. 시작 때 실행과 자정 실행이 겹쳐도 판정 저장이 하루
 * 목표 행을 잠그므로 같은 날은 한 번만 판정된다.
 *
 * <p>서버 시작 실행은 시작 리스너가 아니라 1분 뒤 한 번 도는 {@code @Scheduled}다. 이유와 지연 설정은 {@link StartupJob}에
 * 있다(S15P31E101-579).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DailyGoalJudgmentScheduler {

    /** 정기 실행의 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "coaching.daily-goal-judgment";

    /**
     * 서버 시작 실행의 잠금 이름. 정기 실행과 나눈다. 같은 이름이면 정기 시각 30초 전 안에 시작한 서버의 최소 잠금이 그 회차의 정기 실행을 막는다(리뷰 U1).
     * 시작 실행과 정기 실행이 겹치면 작업 자체가 이미 한 것을 건너뛰므로 한 번만 남는다.
     */
    static final String STARTUP_LOCK = LOCK + ".startup";

    static final String CRON = "0 0 0 * * *";
    static final String ZONE = "Asia/Seoul";

    private final DailyGoalJudgmentService judgmentService;

    @SchedulerLock(name = LOCK)
    @Scheduled(cron = CRON, zone = ZONE)
    public void atMidnight() {
        run();
    }

    @SchedulerLock(name = STARTUP_LOCK)
    @Scheduled(initialDelayString = StartupJob.DELAY, timeUnit = TimeUnit.MINUTES)
    public void onStartup() {
        run();
    }

    private void run() {
        try {
            judgmentService.judgeUnjudgedDays();
        } catch (RuntimeException e) {
            // 회원별 실패는 서비스가 잡는다. 여기까지 온 것은 대상 조회 같은 전체 실패이고, 서버 시작을 막지 않는다
            log.error("하루 목표 판정 작업이 실패했다. 다음 실행 때 다시 시도한다.", e);
        }
    }
}
