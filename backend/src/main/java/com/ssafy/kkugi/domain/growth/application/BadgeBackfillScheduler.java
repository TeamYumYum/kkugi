package com.ssafy.kkugi.domain.growth.application;

import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 서버 시작 때 한 번, 그리고 매일 한 번, 확인하지 않은 뱃지 정의를 기존 회원에게 지급한다(S15P31E101-790 플랜 D12). 처리 로직은 {@link
 * BadgeBackfillService}에 있다.
 *
 * <p>시작 실행은 {@code ApplicationReadyEvent} 리스너가 아니라 지연을 준 {@code @Scheduled}다. 리스너는 main 스레드에서 돌고 모두
 * 끝나야 health가 UP이 되는데, 회원 수에 비례하는 처리가 그 자리에 있으면 배포의 health 확인을 넘긴다. 지연만 주면 Spring이 한 번만
 * 돌린다(S15P31E101-545, Coaching {@code StartupJob}과 같은 방식).
 *
 * <p>지연은 설정 {@code kkugi.growth.startup-delay-minutes}(기본 1분)다. 테스트 설정은 하루로 늘린다. 캐시된 컨텍스트에서 테스트 중에
 * 돌면 다른 테스트의 회원에게 뱃지를 지급하기 때문이다.
 *
 * <p>매일 한국 시간 04:50에 같은 처리를 한 번 더 돌린다(S15P31E101-790 리뷰 U3). 시작 실행이 작업 잠금에 막혀 돌지 못했거나, 도중에 서버가
 * 꺼졌거나, 일부 회원이 실패해 정의가 확인하지 않은 채로 남아도 다음 배포를 기다리지 않고 하루 안에 회복된다. 확인하지 않은 정의가 없는 날에는 정의 조회 하나로 끝난다.
 *
 * <p>blue/green 배포 중에는 서버 두 대가 함께 뜬다. 작업 잠금으로 한 대만 돌린다(S15P31E101-509). 처리가 회원 수에 비례하므로 두 실행 모두 잠금을
 * 최대 30분 쥔다. 잠금이 풀린 뒤 겹쳐 돌아도 지급이 멱등이라 결과는 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BadgeBackfillScheduler {

    /** 매일 실행의 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "growthBadgeBackfill";

    /** 서버 시작 실행의 잠금 이름. 매일 실행과 나눈다. 같은 이름이면 04:50 직전에 시작한 서버의 잠금이 그 날의 매일 실행을 막는다 */
    static final String STARTUP_LOCK = LOCK + ".startup";

    static final String CRON = "0 50 4 * * *";
    static final String ZONE = "Asia/Seoul";

    /** 두 실행이 잠금을 쥐는 최대 시간이다. 처리가 회원 수에 비례하므로 기본값(10분)보다 길게 둔다 */
    static final String LOCK_AT_MOST_FOR = "PT30M";

    static final String DELAY = "${kkugi.growth.startup-delay-minutes:1}";

    private final BadgeBackfillService backfill;

    @SchedulerLock(name = LOCK, lockAtMostFor = LOCK_AT_MOST_FOR)
    @Scheduled(cron = CRON, zone = ZONE)
    public void daily() {
        run("다음 매일 실행 때 다시 확인한다.");
    }

    @SchedulerLock(name = STARTUP_LOCK, lockAtMostFor = LOCK_AT_MOST_FOR)
    @Scheduled(initialDelayString = DELAY, timeUnit = TimeUnit.MINUTES)
    public void onStartup() {
        run("매일 실행 때 다시 확인한다.");
    }

    private void run(String nextAttempt) {
        try {
            backfill.run();
        } catch (RuntimeException e) {
            // 정의나 회원 목록을 읽지 못한 전체 실패다. 시각을 채우지 않았으므로 다음 실행이 다시 확인한다
            log.error("뱃지 정의의 기존 회원 확인이 중단되었다. {}", nextAttempt, e);
        }
    }
}
