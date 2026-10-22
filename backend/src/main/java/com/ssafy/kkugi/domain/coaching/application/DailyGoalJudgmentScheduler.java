package com.ssafy.kkugi.domain.coaching.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 하루 목표 판정을 언제 돌리는가. 매일 한국 시간 자정에 돌고, 서버가 시작될 때도 한 번 돈다. 자정에 서버가 꺼져 있었던 날을 바로 채우기 위해서다. 이미 판정된 날은
 * 건너뛰므로 여러 번 돌아도 결과가 같다. 앱 서버는 한 대라 작업 단위 잠금은 두지 않는다. 시작 때 실행과 자정 실행이 겹쳐도 판정 저장이 하루 목표 행을 잠그므로 같은
 * 날은 한 번만 판정된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DailyGoalJudgmentScheduler {

    static final String CRON = "0 0 0 * * *";
    static final String ZONE = "Asia/Seoul";

    private final DailyGoalJudgmentService judgmentService;

    @Scheduled(cron = CRON, zone = ZONE)
    public void atMidnight() {
        run();
    }

    @EventListener(ApplicationReadyEvent.class)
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
