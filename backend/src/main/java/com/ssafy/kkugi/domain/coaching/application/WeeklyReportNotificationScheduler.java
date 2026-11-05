package com.ssafy.kkugi.domain.coaching.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 주간 리포트 도착 알림을 언제 보내는가(Q-COACH-06, S15P31E101-460 D8). 매주 월요일 한국 시간 09:00에 돈다. 서버 시작 때의 실행은 {@link
 * WeeklyReportStartup}이 리포트 생성 뒤 순서로 부른다(리뷰 V1). 이미 보낸 리포트는 건너뛴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyReportNotificationScheduler {

    /** 작업 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "coaching.weekly-report-notification";

    static final String CRON = "0 0 9 * * MON";
    static final String ZONE = "Asia/Seoul";

    private final WeeklyReportNotificationService service;

    @SchedulerLock(name = LOCK)
    @Scheduled(cron = CRON, zone = ZONE)
    public void atMondayMorning() {
        try {
            service.notifyLastWeek();
        } catch (RuntimeException e) {
            log.error("주간 리포트 알림 작업이 실패했다. 다음 실행 때 다시 시도한다.", e);
        }
    }
}
