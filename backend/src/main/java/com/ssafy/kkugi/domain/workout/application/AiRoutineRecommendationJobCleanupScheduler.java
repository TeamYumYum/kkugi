package com.ssafy.kkugi.domain.workout.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 끝난 AI 루틴 추천 작업의 정리를 매일 한국 시간 04:50에 한 번 돌린다(S15P31E101-807). 04:50은 운동 탈퇴 정리(04:00)와 발행 기록
 * 정리(04:40) 뒤다. 서버가 여러 대여도 작업 잠금이 한 대만 돌린다. 건너뛴 날이 있어도 다음 날 7일이 지난 작업을 모두 지우므로 빠지는 작업이 없다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiRoutineRecommendationJobCleanupScheduler {

    /** 작업 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "workout.ai-routine-job-cleanup";

    static final String CRON = "0 50 4 * * *";
    static final String ZONE = "Asia/Seoul";

    private final AiRoutineRecommendationJobCleanup cleanup;

    @SchedulerLock(name = LOCK)
    @Scheduled(cron = CRON, zone = ZONE)
    public void daily() {
        try {
            cleanup.cleanUp();
        } catch (RuntimeException e) {
            log.error("AI 루틴 추천 작업 정리가 실패했다. 다음 날 다시 시도한다.", e);
        }
    }
}
