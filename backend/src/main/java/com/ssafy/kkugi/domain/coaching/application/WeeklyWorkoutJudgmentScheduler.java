package com.ssafy.kkugi.domain.coaching.application;

import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 주간 운동 마감 판정을 언제 돌리는가(S15P31E101-259 D6). 매일 한국 시간 00:01에 돌고, 서버가 시작될 때도 한 번 돈다. 판정 안 된 지난 주(최근
 * 4주)만 보므로 평소에는 월요일 실행이 지난주를 마감하고, 나머지 날은 할 일이 없다. 매일 도는 이유는 어떤 회원·주의 판정이 일시적인 DB 오류로 실패해도 다음 날 다시
 * 시도하게 하려는 것이다(리뷰 R2 F2). 마감 시각에 서버가 꺼져 있었던 주도 시작 때 실행이 채운다.
 *
 * <p>00:00 정각이 아니라 1분 뒤에 도는 이유는, 일요일 23:59대에 저장을 시작해 00:00을 몇 초 넘겨 커밋된 운동을 마감 조회가 놓치지 않게 하려는 것이다.
 * 판정 기준(서버 처음 저장 시각이 다음 월요일 00:00 전)은 그대로다. 이미 판정된 주는 건너뛰므로 여러 번 돌아도 결과가 같다. 시작 때 실행과 정기 실행이 겹쳐도 판정
 * 행의 유일 키가 한쪽만 남긴다.
 *
 * <p>서버 시작 실행은 시작 리스너가 아니라 1분 뒤 한 번 도는 {@code @Scheduled}다. 이유와 지연 설정은 {@link StartupJob}에
 * 있다(S15P31E101-579).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyWorkoutJudgmentScheduler {

    /** 정기 실행의 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "coaching.weekly-workout-judgment";

    /**
     * 서버 시작 실행의 잠금 이름. 정기 실행과 나눈다. 같은 이름이면 정기 시각 30초 전 안에 시작한 서버의 최소 잠금이 그 회차의 정기 실행을 막는다(리뷰 U1).
     * 시작 실행과 정기 실행이 겹치면 작업 자체가 이미 한 것을 건너뛰므로 한 번만 남는다.
     */
    static final String STARTUP_LOCK = LOCK + ".startup";

    static final String CRON = "0 1 0 * * *";
    static final String ZONE = "Asia/Seoul";

    private final WeeklyWorkoutJudgmentService judgmentService;

    @SchedulerLock(name = LOCK)
    @Scheduled(cron = CRON, zone = ZONE)
    public void atWeekClose() {
        run();
    }

    @SchedulerLock(name = STARTUP_LOCK)
    @Scheduled(initialDelayString = StartupJob.DELAY, timeUnit = TimeUnit.MINUTES)
    public void onStartup() {
        run();
    }

    private void run() {
        try {
            judgmentService.closeUnjudgedWeeks();
        } catch (RuntimeException e) {
            // 회원·주별 실패는 서비스가 잡는다. 여기까지 온 것은 대상 조회 같은 전체 실패이고, 서버 시작을 막지 않는다
            log.error("주간 운동 마감 판정 작업이 실패했다. 다음 실행 때 다시 시도한다.", e);
        }
    }
}
