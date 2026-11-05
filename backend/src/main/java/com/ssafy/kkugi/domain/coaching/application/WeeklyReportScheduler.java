package com.ssafy.kkugi.domain.coaching.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 지난주 주간 리포트를 언제 만드는가(Q-COACH-06, S15P31E101-460 D3). 매주 월요일 한국 시간 00:30에 돈다. 00:30은 자정 하루 목표 판정과
 * 00:01 주간 운동 마감 뒤라서 일요일 판정까지 읽는다. 서버 시작 때의 실행은 {@link WeeklyReportStartup}이 판정 뒤 순서로 부른다(리뷰
 * V1·V2). 이미 만든 회원은 건너뛰므로 여러 번 돌아도 결과가 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyReportScheduler {

    /** 작업 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "coaching.weekly-report-creation";

    static final String CRON = "0 30 0 * * MON";
    static final String ZONE = "Asia/Seoul";

    private final WeeklyReportService service;

    @SchedulerLock(name = LOCK)
    @Scheduled(cron = CRON, zone = ZONE)
    public void atMonday() {
        try {
            service.createLastWeek();
        } catch (RuntimeException e) {
            // 회원별 실패는 서비스가 잡는다. 여기까지 온 것은 대상 조회 같은 전체 실패다
            log.error("주간 리포트 생성 작업이 실패했다. 다음 실행 때 다시 시도한다.", e);
        }
    }
}
